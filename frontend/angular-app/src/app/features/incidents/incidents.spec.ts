import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { routes } from '../../app.routes';
import { authInterceptor } from '../../core/auth.interceptor';
import { AuthService } from '../../core/auth.service';
import { API_ORIGIN } from '../../core/api';
import { validId } from './incident-api';

const id = '9007199254740993';
const scope = { incidentId: id, orderId: '4', lineId: '5', simulated: true };
const incident = {
  ...scope,
  caseId: '3',
  type: 'PARTIAL_DELIVERY',
  priority: 'HIGH',
  status: 'OPEN',
  detectedAt: '2026-01-01T00:00:00Z',
};
const context = { ...scope, productId: '6', unit: 'kg', evaluatedAt: incident.detectedAt };
describe('Incident workspace', () => {
  let http: HttpTestingController, base: string, role: string;
  const unauthorized = vi.fn();
  beforeEach(() => {
    role = 'PROCUREMENT_EXECUTIVE';
    TestBed.configureTestingModule({
      providers: [
        provideRouter(routes),
        provideHttpClient(withInterceptors([authInterceptor])),
        provideHttpClientTesting(),
        {
          provide: AuthService,
          useValue: {
            hasSession: () => true,
            user: () => ({ displayName: 'Test', roles: [role] }),
            accessToken: () => 'test-only',
            unauthorized,
          },
        },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    base = TestBed.inject(API_ORIGIN) + '/api/incidents';
  });
  afterEach(() => http.verify());
  it('accepts canonical positive signed long IDs without JS rounding', () => {
    expect(validId('9223372036854775807')).toBe(true);
    for (const bad of ['0', '01', '-1', '9223372036854775808', '1.5', '1/impact'])
      expect(validId(bad)).toBe(false);
  });
  it('denies finance before HTTP', async () => {
    role = 'AUTHORIZED_FINANCE_USER';
    await RouterTestingHarness.create('/incidents/4');
    expect(TestBed.inject(Router).url).toBe('/access-denied');
  });
  it('rejects invalid pages before HTTP', async () => {
    const h = await RouterTestingHarness.create('/incidents?page=10001');
    expect(h.routeNativeElement?.textContent).toContain('Invalid incident');
  });
  it('renders loading, exact ID links and subsequent empty pages', async () => {
    const h = await RouterTestingHarness.create('/incidents');
    expect(h.routeNativeElement?.textContent).toContain('Loading');
    const req = http.expectOne(base + '?page=0&size=20');
    expect(req.request.headers.get('Authorization')).toBe('Bearer test-only');
    req.flush({ page: 0, size: 20, items: [incident], hasNext: true });
    h.detectChanges();
    expect(
      h.routeNativeElement?.querySelector('a[href="/incidents/' + id + '?page=0"]'),
    ).toBeTruthy();
    await h.navigateByUrl('/incidents?page=1');
    http
      .expectOne(base + '?page=1&size=20')
      .flush({ page: 1, size: 20, items: [], hasNext: false });
    h.detectChanges();
    expect(h.routeNativeElement?.textContent).toContain('No incidents on this page');
  });
  it.each([
    [403, 'Access denied'],
    [404, 'not found'],
    [401, 'Session expired'],
    [500, 'Unable to load'],
  ] as const)('handles %s without child reads', async (status, message) => {
    const h = await RouterTestingHarness.create('/incidents/' + id);
    http.expectOne(base + '/' + id).flush('private detail', { status, statusText: 'Error' });
    h.detectChanges();
    expect(h.routeNativeElement?.textContent).toContain(message);
    expect(h.routeNativeElement?.textContent).not.toContain('private detail');
    if (status === 401) expect(unauthorized).toHaveBeenCalledWith('test-only');
  });
  it('rejects mismatched detail scope', async () => {
    const h = await RouterTestingHarness.create('/incidents/' + id);
    http
      .expectOne(base + '/' + id)
      .flush({ incident, context: { ...context, lineId: '99' }, evidenceCount: 0 });
    h.detectChanges();
    expect(h.routeNativeElement?.textContent).toContain('Unable to load');
  });
  async function loadDetail(basis?: string[]) {
    const h = await RouterTestingHarness.create('/incidents/' + id);
    const get = (suffix: string, body: object) =>
      http.expectOne({ method: 'GET', url: base + '/' + id + suffix }).flush(body);
    get('', { incident, context, evidenceCount: 1 });
    get('/evidence', {
      context,
      items: [
        {
          evidenceId: '7',
          sourceId: id,
          sourceType: 'GRN',
          role: 'RECEIPT',
          validity: 'VALID',
          simulated: true,
          observedAt: incident.detectedAt,
        },
      ],
    });
    get('/audit', {
      context,
      items: [
        {
          eventId: '8',
          action: 'DELIVERY_INCIDENT_CREATED',
          outcome: 'SUCCESS',
          occurredAt: incident.detectedAt,
        },
      ],
    });
    get('/impact', {
      context,
      operationalStatus: 'UNKNOWN',
      invoiceQuantity: null,
      balances: [],
      requirements: [],
      reasons: [],
      simulation: {
        available: '700',
        potentialShortage: '200.0000',
        status: 'SHORTAGE_IDENTIFIED',
        assumptions: ['ASSUMED_INBOUND'],
      },
    });
    get('/investigation', {
      ...scope,
      operationalStatus: 'UNKNOWN',
      evaluatedAt: incident.detectedAt,
      recommendations: basis
        ? [{ action: 'CHECK_DEMAND', title: 'Check demand', rationale: '<em>Review demand</em>', basis }]
        : undefined,
      findings: [
        {
          kind: 'FACT',
          code: 'TEST',
          explanation: '<em>Literal</em>',
          value: null,
          reasons: [],
          references: [],
        },
      ],
    });
    get('/discrepancy', {
      context,
      ordered: '9007199254740993.0100',
      received: null,
      outstanding: null,
      claimed: '0',
      excess: null,
      claimMinusReceived: null,
      findings: [],
      receiptReasons: [],
      claimIssues: [],
      position: 'UNDETERMINED',
    });
    h.detectChanges();
    return h.routeNativeElement!;
  }

  it('renders explained advisory steps as text without issuing action requests', async () => {
    const page = await loadDetail(['TEST']);
    expect(page.textContent).toContain('Advisory only');
    expect(page.textContent).toContain('1. Check demand');
    expect(page.textContent).toContain('<em>Review demand</em>');
    expect(page.textContent).toContain('Based on TEST');
    expect(page.querySelector('em')).toBeNull();
  });

  it('rejects a plan citing an absent finding', async () => {
    const page = await loadDetail(['UNRELATED']);
    expect(page.textContent).toContain('Unable to load');
    expect(page.textContent).not.toContain('Check demand');
  });

  it('reads all detail resources, preserving null, exact decimals and conditional impact', async () => {
    const page = await loadDetail();
    for (const value of [
      'No recommendations available',
      'GRN',
      'DELIVERY_INCIDENT_CREATED',
      'UNKNOWN',
      'Unknown',
      'Conditional simulation only',
      '200.0000',
      '9007199254740993.0100',
      '<em>Literal</em>',
    ])
      expect(page.textContent).toContain(value);
  });
});
