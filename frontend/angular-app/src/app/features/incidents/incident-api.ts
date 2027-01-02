import { inject, Injectable } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { forkJoin, map, switchMap, throwError } from 'rxjs';
import { API_ORIGIN } from '../../core/api';

interface Scope {
  incidentId: string;
  orderId: string;
  lineId: string;
  simulated: boolean;
}
interface Summary extends Scope {
  caseId: string;
  type: string;
  status: string;
  priority: string;
  detectedAt: string;
}
interface Context extends Scope {
  productId: string;
  unit: string;
  evaluatedAt: string;
}
interface Detail {
  incident: Summary;
  context: Context;
  evidenceCount: number;
}
interface Page {
  page: number;
  size: number;
  hasNext: boolean;
  items: Summary[];
}
type Quantity = string | null;
interface Discrepancy {
  context: Context;
  ordered: string;
  claimed: Quantity;
  received: Quantity;
  outstanding: Quantity;
  excess: Quantity;
  claimMinusReceived: Quantity;
  position: string;
  comparison: string | null;
  commitmentTiming: string | null;
  findings: string[];
  receiptReasons: string[];
  claimIssues: string[];
}
interface Impact {
  context: Context;
  operationalStatus: string;
  reasons: string[];
  invoiceQuantity: Quantity;
  balances: { value: string; unit: string; effectiveAt: string }[];
  requirements: { value: string; unit: string; dueAt: string }[];
  simulation: null | {
    status: string;
    available: string;
    potentialShortage: string;
    assumptions: string[];
  };
}
interface Investigation {
  incidentId: string;
  simulated: boolean;
  evaluatedAt: string;
  operationalStatus: string;
  recommendations?: {
    action: string;
    title: string;
    rationale: string;
    basis: string[];
  }[];
  findings: {
    kind: string;
    code: string;
    value: Quantity;
    unit: string | null;
    explanation: string;
    references: { type: string; id: string }[];
    reasons: string[];
  }[];
}
interface Evidence {
  context: Context;
  items: {
    evidenceId: string;
    sourceType: string;
    sourceId: string;
    role: string;
    observedAt: string;
    validity: string;
    simulated: boolean;
  }[];
}
interface Audit {
  context: Context;
  items: { eventId: string; action: string; outcome: string; occurredAt: string }[];
}

export function validId(id: string) {
  return (
    typeof id === 'string' &&
    /^[1-9]\d{0,18}$/.test(id) &&
    (id.length < 19 || id <= '9223372036854775807')
  );
}
function check(ok: boolean) {
  if (!ok) throw new Error('Invalid incident response');
}
function summary(s: Summary) {
  check(
    [s.incidentId, s.orderId, s.caseId, s.lineId].every(validId) &&
      typeof s.simulated === 'boolean',
  );
}
@Injectable({ providedIn: 'root' })
export class IncidentApi {
  private http = inject(HttpClient);
  private base = inject(API_ORIGIN) + '/api/incidents';
  list(page: number) {
    if (!Number.isInteger(page) || page < 0 || page > 10000)
      return throwError(() => new Error('Invalid page'));
    return this.http.get<Page>(this.base, { params: { page, size: 20 } }).pipe(
      map((p) => {
        check(
          p.page === page &&
            p.size === 20 &&
            typeof p.hasNext === 'boolean' &&
            Array.isArray(p.items),
        );
        p.items.forEach(summary);
        return p;
      }),
    );
  }
  read(id: string) {
    if (!validId(id)) return throwError(() => new Error('Invalid incident'));
    const url = this.base + '/' + id;
    return this.http.get<Detail>(url).pipe(
      switchMap(({ incident, context, evidenceCount }) => {
        summary(incident);
        check(incident.incidentId === id && validId(context.productId));
        const matches = (s: Scope) =>
          s.incidentId === id &&
          s.simulated === incident.simulated &&
          s.orderId === incident.orderId &&
          s.lineId === incident.lineId;
        check(matches(context));
        return forkJoin({
          evidence: this.http.get<Evidence>(url + '/evidence'),
          discrepancy: this.http.get<Discrepancy>(url + '/discrepancy'),
          impact: this.http.get<Impact>(url + '/impact'),
          investigation: this.http.get<Investigation>(url + '/investigation'),
          audit: this.http.get<Audit>(url + '/audit'),
        }).pipe(
          map((parts) => {
            const { discrepancy: d, impact: i, investigation: f, evidence, audit } = parts;
            for (const { context: c } of [d, i, evidence, audit])
              check(matches(c) && c.productId === context.productId && c.unit === context.unit);
            check(
              f.incidentId === id &&
                f.simulated === incident.simulated &&
                evidence.items.length === evidenceCount,
            );
            check(
              [
                d.ordered,
                d.claimed,
                d.received,
                d.outstanding,
                d.excess,
                d.claimMinusReceived,
                i.invoiceQuantity,
                ...i.balances.map((b) => b.value),
                ...i.requirements.map((r) => r.value),
                ...f.findings.map((x) => x.value),
                ...(i.simulation ? [i.simulation.available, i.simulation.potentialShortage] : []),
              ].every((q) => q === null || (typeof q === 'string' && /^-?\d+(\.\d+)?$/.test(q))),
            );
            check(
              evidence.items.every(
                (e) => validId(e.evidenceId) && typeof e.sourceId === 'string',
              ) &&
                audit.items.every((e) => validId(e.eventId)) &&
                f.findings.every((x) => x.references.every((r) => typeof r.id === 'string')),
            );
            // A pre-7.19 backend can still serve the original investigation.
            const steps = f.recommendations;
            if (steps !== undefined) {
              const codes = new Set(f.findings.map((finding) => finding.code));
              check(
                Array.isArray(steps) &&
                  new Set(steps.map((step) => step.action)).size === steps.length &&
                  steps.every(
                    (step) =>
                      [step.action, step.title, step.rationale].every(
                        (text) => typeof text === 'string' && text.trim().length > 0,
                      ) &&
                      Array.isArray(step.basis) &&
                      step.basis.length > 0 &&
                      step.basis.every((code) => codes.has(code)),
                  ),
              );
            }
            return { incident, context, ...parts };
          }),
        );
      }),
    );
  }
}
