import { ReviewRequest } from '../reviews/reviews';
import { Component, inject } from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { toSignal } from '@angular/core/rxjs-interop';
import { Subject, defer, combineLatest, catchError, map, of, startWith, switchMap } from 'rxjs';
import { IncidentApi, validId } from './incident-api';

export function failure(error: unknown) {
  const status = error instanceof HttpErrorResponse ? error.status : 0;
  switch (status) {
    case 401:
      return 'Session expired. Sign in again.';
    case 403:
      return 'Access denied. Check your procurement role.';
    case 404:
      return 'Incident not found or unavailable.';
    case 400:
      return 'Invalid incident or page.';
    default:
      return 'Unable to load incident data. Try refreshing.';
  }
}

@Component({ imports: [RouterLink, ReviewRequest], templateUrl: './incidents.html', styleUrl: './incidents.scss' })
export class Incidents {
  private route = inject(ActivatedRoute);
  private api = inject(IncidentApi);
  readonly refresh = new Subject<void>();
  readonly state = toSignal(
    combineLatest([
      this.refresh.pipe(startWith(undefined)),
      this.route.paramMap,
      this.route.queryParamMap,
    ]).pipe(
      switchMap(() => {
        const { paramMap, queryParamMap } = this.route.snapshot;
        const id = paramMap.get('id');
        const raw = queryParamMap.get('page') ?? '0';
        if (
          !/^(0|[1-9]\d{0,4})$/.test(raw) ||
          +raw > 10000 ||
          queryParamMap.getAll('page').length > 1 ||
          (id !== null && !validId(id))
        )
          return of({ kind: 'error' as const, message: 'Invalid incident or page.' });
        const request = id
          ? this.api.read(id).pipe(map((data) => ({ kind: 'detail' as const, data, page: +raw })))
          : this.api.list(+raw).pipe(map((data) => ({ kind: 'list' as const, data })));
        return defer(() => request).pipe(
          startWith({ kind: 'loading' as const }),
          catchError((e) => of({ kind: 'error' as const, message: failure(e) })),
        );
      }),
    ),
  );
}
