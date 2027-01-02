import { Routes } from '@angular/router';
import { authGuard, guestGuard, roleGuard } from './core/guards';
import { areas } from './core/areas';
import { Login } from './features/login/login';

const dashboard = () => import('./features/dashboard/dashboard').then((m) => m.Dashboard);

export const routes: Routes = [
  { path: 'login', component: Login, canActivate: [guestGuard], title: 'Sign in · ResolveAI' },
  { path: '', pathMatch: 'full', redirectTo: 'dashboard' },
  {
    path: '',
    canActivate: [authGuard],
    canActivateChild: [authGuard],
    loadComponent: () => import('./layout/workspace').then((m) => m.Workspace),
    children: [
      { path: 'dashboard', loadComponent: dashboard, title: 'Dashboard · ResolveAI' },
      ...['incidents', 'incidents/:id'].map((path) => ({
        path,
        canActivate: [roleGuard('PROCUREMENT_EXECUTIVE')],
        loadComponent: () => import('./features/incidents/incidents').then((m) => m.Incidents),
        title: 'Incidents · ResolveAI',
      })),
      {
        path: 'invoice-reviews',
        canActivate: [roleGuard('AUTHORIZED_FINANCE_USER')],
        loadComponent: () => import('./features/reviews/reviews').then((m) => m.Reviews),
        title: 'Invoice reviews · ResolveAI',
      },
      ...areas.map((area) => ({
        path: area.path,
        loadComponent: dashboard,
        canActivate: [roleGuard(area.role)],
        title: area.title + ' access · ResolveAI',
        data: { area },
      })),
      {
        path: 'access-denied',
        loadComponent: dashboard,
        data: { denied: true },
        title: 'Access denied · ResolveAI',
      },
    ],
  },
  { path: '**', redirectTo: 'dashboard' },
];
