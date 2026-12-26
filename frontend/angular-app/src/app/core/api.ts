import { InjectionToken } from '@angular/core';

// Supply an absolute origin without a trailing slash. Override this provider for deployment.
export const API_ORIGIN = new InjectionToken<string>('ResolveAI API origin', {
  providedIn: 'root',
  factory: () => 'http://127.0.0.1:8080',
});

export const roleNames = {
  PROCUREMENT_EXECUTIVE: 'Procurement Executive',
  WAREHOUSE_MANAGER: 'Warehouse Manager',
  AUTHORIZED_FINANCE_USER: 'Authorized Finance User',
} as const;

export type Role = keyof typeof roleNames;
export interface User {
  readonly userId: number;
  readonly username: string;
  readonly displayName: string;
  readonly active: boolean;
  readonly roles: readonly Role[];
}

export interface Credentials {
  username: string;
  password: string;
}

export interface LoginResponse {
  accessToken: string;
  tokenType: 'Bearer';
  expiresIn: number;
  user: User;
}

export function validUser(user: User): boolean {
  return (
    user?.active === true &&
    Number.isSafeInteger(user.userId) &&
    user.userId > 0 &&
    typeof user.username === 'string' &&
    !!user.username.trim() &&
    typeof user.displayName === 'string' &&
    !!user.displayName.trim() &&
    Array.isArray(user.roles) &&
    user.roles.every((role) => typeof role === 'string' && Object.hasOwn(roleNames, role))
  );
}
