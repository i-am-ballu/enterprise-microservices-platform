import { TestBed } from '@angular/core/testing';
import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { routes } from '../../app.routes';
import { API_ORIGIN } from '../../core/api';
import { authInterceptor } from '../../core/auth.interceptor';
import { AuthService } from '../../core/auth.service';
import { Reviews, ReviewRequest } from './reviews';

const review = { reviewId: '9007199254740993', invoiceId: '101', status: 'UNDER_REVIEW' };
const evidenceVersion = 'a'.repeat(64);
const evidence = {
  orderId: '2',
  lineId: '3',
  productId: '7',
  invoiceId: '101',
  invoiceLineId: '25',
  unit: 'EA',
  ordered: '1000.0000',
  received: '700.0000',
  invoiced: '1000.0000',
  match: 'MISMATCH',
  simulated: true,
  receiptLines: ['50'],
  reviews: [],
  reasons: [],
  financial: {
    supplierId: '5',
    number: 'INV',
    date: '2026-01-01',
    reference: 'fixture',
    currency: 'USD',
    price: '1',
    amount: '1000',
    total: '1000',
    uniqueNumber: true,
  },
};

describe('Scoped invoice reviews', () => {
  let http: HttpTestingController, base: string, role: string;
  beforeEach(() => {
    role = 'AUTHORIZED_FINANCE_USER';
    TestBed.configureTestingModule({
      providers: [
        provideRouter(routes),
        provideHttpClient(withInterceptors([authInterceptor])),
        provideHttpClientTesting(),
        {
          provide: AuthService,
          useValue: {
            hasSession: () => true,
            accessToken: () => 'test-only',
            user: () => ({ displayName: 'Test', roles: [role] }),
          },
        },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    base = TestBed.inject(API_ORIGIN) + '/api/invoice-reviews';
  });
  afterEach(() => http.verify());

  function workspace(match = evidence.match, status = review.status, financialChecksPassed = true) {
    const fixture = TestBed.createComponent(Reviews);
    const queue = http.expectOne(base);
    expect(queue.request.headers.get('Authorization')).toBe('Bearer test-only');
    queue.flush({ items: [{ ...review, status }], hasNext: false });
    fixture.componentInstance.open(review.reviewId);
    http.expectOne(base + '/' + review.reviewId).flush({
      review: { ...review, status },
      evidence: {
        ...evidence,
        match,
        received: match === 'MATCHED' ? '1000.0000' : evidence.received,
      },
      history:
        status === 'PENDING_REVIEW'
          ? []
          : [
              {
                fromStatus: 'PENDING_REVIEW',
                toStatus: 'UNDER_REVIEW',
                at: '2026-12-01T00:00:00Z',
                reason: 'Initial receipt check',
                eventId: '75',
                evidence,
              },
            ],
      financialChecksPassed,
      evidenceVersion,
    });
    fixture.detectChanges();
    return fixture;
  }

  it('denies Procurement access before loading Finance records', async () => {
    role = 'PROCUREMENT_EXECUTIVE';
    const h = await RouterTestingHarness.create('/invoice-reviews');
    expect(h.routeNativeElement?.textContent).toContain('Access denied');
    http.expectNone(base);
  });

  it('keeps identifiers and decimals exact and requires evidence for approval', () => {
    const f = workspace();
    expect(f.nativeElement.textContent).toContain(review.reviewId);
    expect(f.nativeElement.textContent).toContain('700.0000');
    const button = [...f.nativeElement.querySelectorAll('button')].find((b) =>
      b.textContent.includes('Approve invoice'),
    );
    expect(button.disabled).toBe(true);
    f.componentInstance.choice.set('APPROVE');
    f.componentInstance.reason.set('Attempted bypass');
    f.componentInstance.submit();
    http.expectNone(base + '/' + review.reviewId + '/decisions');
  });

  it('preserves the original mismatch separately after receipt completion', () => {
    const f = workspace('MATCHED');
    const text = f.nativeElement.textContent.replace(/\s+/g, ' ');
    expect(text).toContain('Current evidence · MATCHED');
    expect(text).toContain('At decision · MISMATCH · Ordered 1000.0000 · Received 700.0000');
  });

  it('blocks approval on matching quantities with incomplete financial checks', () => {
    const f = workspace('MATCHED', 'UNDER_REVIEW', false);
    expect(f.nativeElement.textContent).toContain('Approval blocked');
    f.componentInstance.choice.set('APPROVE');
    f.componentInstance.reason.set('No override');
    f.componentInstance.submit();
    http.expectNone(base + '/' + review.reviewId + '/decisions');
  });

  it('only offers Start on pending reviews', () => {
    const f = workspace('MATCHED', 'PENDING_REVIEW');
    expect(f.nativeElement.textContent).toContain('Start review');
    expect(f.nativeElement.textContent).not.toContain('Approve invoice');
  });

  it('requires an explicit decision and reason, prevents duplicate posts and discards stale evidence', () => {
    const f = workspace('MATCHED');
    const c = f.componentInstance;
    const path = base + '/' + review.reviewId + '/decisions';
    c.choice.set('APPROVE');
    c.submit();
    http.expectNone(path);
    c.reason.set('Verified invoice and receipt');
    c.submit();
    c.submit();
    const request = http.expectOne({ method: 'POST', url: path });
    expect(request.request.body).toEqual({
      decision: 'APPROVE',
      reason: c.reason(),
      evidenceVersion,
    });
    request.flush({}, { status: 409, statusText: 'Conflict' });
    expect(c.detail()).toBeNull();
    expect(c.error()).toContain('Refresh');
  });

  it('submits only the finance recommendation without choosing an assignee', () => {
    const f = TestBed.createComponent(ReviewRequest);
    f.componentRef.setInput('incidentId', '7');
    f.componentInstance.send();
    f.componentInstance.send();
    const r = http.expectOne({ method: 'POST', url: base + '/requests/7' });
    expect(r.request.body).toEqual({ action: 'REQUEST_FINANCE_REVIEW' });
    r.flush({ ...review, status: 'PENDING_REVIEW' });
    expect(f.componentInstance.message()).toContain('PENDING_REVIEW');
  });
});
