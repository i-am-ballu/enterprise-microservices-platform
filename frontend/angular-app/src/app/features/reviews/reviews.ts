import { Component, inject, input, signal } from '@angular/core';
import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { DestroyRef } from '@angular/core';
import { API_ORIGIN } from '../../core/api';
import { validId } from '../incidents/incident-api';

type State = 'PENDING_REVIEW' | 'UNDER_REVIEW' | 'APPROVED' | 'REJECTED';
type Decision = 'START' | 'APPROVE' | 'REJECT';
interface Summary {
  reviewId: string;
  invoiceId: string;
  status: State;
}
interface Detail {
  review: Summary;
  evidenceVersion: string;
  financialChecksPassed: boolean;
  evidence: {
    orderId: string;
    lineId: string;
    productId: string;
    invoiceId: string;
    invoiceLineId: string;
    ordered: string;
    received: string | null;
    invoiced: string;
    unit: string;
    simulated: boolean;
    match: 'MATCHED' | 'MISMATCH' | 'UNKNOWN' | 'REVIEW_REQUIRED';
    receiptLines: string[];
    reviews: string[];
    reasons: string[];
    financial: {
      supplierId: string;
      number: string;
      date: string;
      reference: string;
      currency: string | null;
      total: string | null;
      price: string | null;
      amount: string | null;
      uniqueNumber: boolean;
    };
  };
  history: {
    fromStatus: State;
    toStatus: State;
    reason: string;
    at: string;
    eventId: string;
    evidence: Detail['evidence'];
  }[];
}

function errorText(e: HttpErrorResponse) {
  switch (e.status) {
    case 401:
      return 'Session expired. Sign in again.';
    case 403:
      return 'Access denied. Check your current role.';
    case 404:
      return 'Review unavailable or no longer assigned.';
    case 409:
      return 'Review or evidence changed, or this action is unavailable. Refresh before proceeding.';
    default:
      return 'Unable to confirm the result. Refresh before trying again.';
  }
}

@Component({
  selector: 'app-review-request',
  template: `
    <button type="button" [disabled]="busy() || sent()" (click)="send()">
      Request Finance review
    </button>
    <p role="status">{{ message() }}</p>
  `,
  styles:
    'button {color:var(--teal); font-weight:650; text-decoration:underline} button:disabled {opacity:.65}',
})
export class ReviewRequest {
  readonly incidentId = input.required<string>();
  readonly busy = signal(false);
  readonly sent = signal(false);
  readonly message = signal('');
  private http = inject(HttpClient);
  private destroy = inject(DestroyRef);
  private url = inject(API_ORIGIN) + '/api/invoice-reviews/requests/';

  send() {
    if (this.busy() || this.sent() || !validId(this.incidentId())) return;
    this.busy.set(true);
    this.http
      .post<Summary>(this.url + this.incidentId(), { action: 'REQUEST_FINANCE_REVIEW' })
      .pipe(takeUntilDestroyed(this.destroy))
      .subscribe({
        next: (row) => {
          this.sent.set(true);
          this.busy.set(false);
          this.message.set('Finance review #' + row.reviewId + ' · ' + row.status);
        },
        error: (e) => {
          this.message.set(errorText(e));
          this.busy.set(false);
        },
      });
  }
}

@Component({ templateUrl: './reviews.html', styleUrl: './reviews.scss' })
export class Reviews {
  private http = inject(HttpClient);
  private url = inject(API_ORIGIN) + '/api/invoice-reviews';
  private destroy = inject(DestroyRef);
  readonly rows = signal<Summary[]>([]);
  readonly more = signal(false);
  readonly busy = signal(false);
  readonly detail = signal<Detail | null>(null);
  readonly error = signal('');
  readonly message = signal('');
  readonly reason = signal('');
  readonly choice = signal<Decision | null>(null);

  constructor() {
    this.load();
  }

  private fail(e: HttpErrorResponse) {
    this.error.set(errorText(e));
    this.detail.set(null);
    this.rows.set([]);
    this.more.set(false);
    this.busy.set(false);
  }

  load(append = false) {
    if (this.busy()) return;
    this.busy.set(true);
    this.error.set('');
    this.detail.set(null);
    this.reason.set('');
    this.choice.set(null);
    const after = append ? this.rows().at(-1)?.reviewId : undefined;
    this.http
      .get<{ items: Summary[]; hasNext: boolean }>(this.url + (after ? '?after=' + after : ''))
      .pipe(takeUntilDestroyed(this.destroy))
      .subscribe({
        next: (page) => {
          if (!page.items.every((r) => validId(r.reviewId) && validId(r.invoiceId))) {
            this.fail(new HttpErrorResponse({ status: 500 }));
            return;
          }
          this.rows.set(append ? [...this.rows(), ...page.items] : page.items);
          this.more.set(page.hasNext);
          this.busy.set(false);
        },
        error: (e) => this.fail(e),
      });
  }

  open(id: string) {
    if (this.busy() || !validId(id)) return;
    this.busy.set(true);
    this.detail.set(null);
    this.error.set('');
    this.message.set('');
    this.choice.set(null);
    this.reason.set('');
    this.http
      .get<Detail>(this.url + '/' + id)
      .pipe(takeUntilDestroyed(this.destroy))
      .subscribe({
        next: (d) => {
          const b = d.evidence;
          if (
            d.review.reviewId !== id ||
            b.invoiceId !== d.review.invoiceId ||
            ![
              b.orderId,
              b.lineId,
              b.productId,
              b.invoiceId,
              b.invoiceLineId,
              ...b.receiptLines,
              ...b.reviews,
            ].every(validId) ||
            ![b.ordered, b.invoiced, ...(b.received === null ? [] : [b.received])].every(
              (q) => typeof q === 'string' && /^\d+(\.\d+)?$/.test(q),
            ) ||
            !/^[0-9a-f]{64}$/.test(d.evidenceVersion)
          ) {
            this.fail(new HttpErrorResponse({ status: 500 }));
            return;
          }
          this.detail.set(d);
          this.busy.set(false);
        },
        error: (e) => this.fail(e),
      });
  }

  submit() {
    const d = this.detail(),
      decision = this.choice(),
      reason = this.reason().trim();
    if (!d || this.busy() || !decision || !reason || reason.length > 500) return;
    if (
      decision === 'START'
        ? d.review.status !== 'PENDING_REVIEW'
        : d.review.status !== 'UNDER_REVIEW'
    )
      return;
    if (
      decision === 'APPROVE' &&
      (d.evidence.match !== 'MATCHED' || d.financialChecksPassed !== true)
    )
      return;
    this.busy.set(true);
    this.http
      .post<Summary>(this.url + '/' + d.review.reviewId + '/decisions', {
        decision,
        reason,
        evidenceVersion: d.evidenceVersion,
      })
      .pipe(takeUntilDestroyed(this.destroy))
      .subscribe({
        next: (row) => {
          this.message.set('Review #' + row.reviewId + ' · ' + row.status);
          this.busy.set(false);
          this.load();
        },
        error: (e) => this.fail(e),
      });
  }
}
