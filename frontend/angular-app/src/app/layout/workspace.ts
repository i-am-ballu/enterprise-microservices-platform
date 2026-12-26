import { Component, computed, inject, signal } from '@angular/core';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { AuthService } from '../core/auth.service';
import { roleNames } from '../core/api';
import { areas } from '../core/areas';
import { Brand } from '../shared/brand';
import { Icon } from '../shared/icon';

@Component({
  imports: [RouterOutlet, RouterLink, RouterLinkActive, Icon, Brand],
  templateUrl: './workspace.html',
  styleUrl: './workspace.scss',
})
export class Workspace {
  readonly auth = inject(AuthService);
  readonly open = signal(false);
  readonly areas = computed(() =>
    areas.filter((area) => this.auth.user()?.roles.includes(area.role)),
  );
  readonly roles = computed(() =>
    this.auth
      .user()
      ?.roles.map((role) => roleNames[role])
      .join(' · '),
  );
  readonly initials = computed(() =>
    this.auth
      .user()
      ?.displayName.trim()
      .split(/\s+/)
      .slice(0, 2)
      .map((part) => Array.from(part)[0])
      .join('')
      .toUpperCase(),
  );
}
