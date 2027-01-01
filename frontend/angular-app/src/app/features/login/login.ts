import { HttpErrorResponse } from '@angular/common/http';
import { Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router } from '@angular/router';
import { finalize } from 'rxjs';
import { AuthService } from '../../core/auth.service';
import { Brand } from '../../shared/brand';
import { Icon } from '../../shared/icon';

@Component({
  imports: [ReactiveFormsModule, Brand, Icon],
  templateUrl: './login.html',
  styleUrl: './login.scss',
})
export class Login {
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);
  readonly sessionEnded = this.auth.sessionEnded;
  readonly visible = signal(false);
  readonly loading = signal(false);
  readonly error = signal('');
  readonly form = inject(FormBuilder).nonNullable.group({
    username: ['', [Validators.required, Validators.pattern(/^\S(?:.*\S)?$/u)]],
    password: ['', [Validators.required, Validators.pattern(/\S/u)]],
  });

  submit(): void {
    if (this.loading()) return;
    this.error.set('');
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    this.loading.set(true);
    this.auth
      .login(this.form.getRawValue())
      .pipe(
        takeUntilDestroyed(this.destroyRef),
        finalize(() => this.loading.set(false)),
      )
      .subscribe({
        next: () => {
          this.form.reset();
          void this.router.navigateByUrl('/dashboard', { replaceUrl: true });
        },
        error: (error: unknown) => {
          const status = error instanceof HttpErrorResponse ? error.status : undefined;
          this.error.set(
            status === 429
              ? 'Too many sign-in attempts. Wait a minute and try again.'
              : status === 401
                ? 'The username or password is incorrect.'
                : status === 403
                  ? 'Access denied. Contact your workspace administrator.'
                  : 'Unable to reach or verify your workspace. Please try again.',
          );
        },
      });
  }
}
