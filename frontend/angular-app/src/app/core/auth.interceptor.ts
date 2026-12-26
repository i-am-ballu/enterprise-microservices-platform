import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { tap } from 'rxjs';
import { API_ORIGIN } from './api';
import { AuthService, verificationToken } from './auth.service';

export const authInterceptor: HttpInterceptorFn = (request, next) => {
  const origin = inject(API_ORIGIN);
  if (!request.url.startsWith(origin + '/api/')) return next(request);
  const url = new URL(request.url);
  if (
    url.origin !== origin ||
    !url.pathname.startsWith('/api/') ||
    /^\/api\/auth\/login(?:\/|$)/i.test(url.pathname) ||
    /[%;]/.test(url.pathname) ||
    url.pathname.includes('//')
  ) {
    return next(request);
  }

  const auth = inject(AuthService);
  const pending = request.context.get(verificationToken);
  const token = pending ?? auth.accessToken();
  if (!token) return next(request);

  return next(
    request.clone({
      setHeaders: { Authorization: 'Bearer ' + token },
      credentials: 'omit',
      redirect: 'error',
      transferCache: false,
    }),
  ).pipe(
    tap({
      error: (error: unknown) => {
        if (!pending && error instanceof HttpErrorResponse && error.status === 401) {
          auth.unauthorized(token);
        }
      },
    }),
  );
};
