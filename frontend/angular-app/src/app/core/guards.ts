import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { AuthService } from './auth.service';
import { Role } from './api';

export const authGuard: CanActivateFn = () =>
  inject(AuthService).hasSession() || inject(Router).parseUrl('/login');

export const guestGuard: CanActivateFn = () =>
  !inject(AuthService).hasSession() || inject(Router).parseUrl('/dashboard');

export const roleGuard =
  (role: Role): CanActivateFn =>
  () => {
    const auth = inject(AuthService);
    const router = inject(Router);
    if (!auth.hasSession()) return router.parseUrl('/login');
    return auth.user()?.roles.includes(role) || router.parseUrl('/access-denied');
  };
