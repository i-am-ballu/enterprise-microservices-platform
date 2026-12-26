import { Component, computed, inject } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { AuthService } from '../../core/auth.service';
import { areas } from '../../core/areas';
import { roleNames } from '../../core/api';
import { Icon } from '../../shared/icon';

@Component({
  imports: [Icon, RouterLink],
  templateUrl: './dashboard.html',
  styleUrl: './dashboard.scss',
})
export class Dashboard {
  private readonly data = inject(ActivatedRoute).snapshot.data;
  readonly user = inject(AuthService).user;
  readonly roleNames = roleNames;
  readonly area: (typeof areas)[number] | undefined = this.data['area'];
  readonly denied = computed(
    () => this.data['denied'] || (this.area && !this.user()?.roles.includes(this.area.role)),
  );
  readonly guides = computed(() => areas.filter((area) => this.user()?.roles.includes(area.role)));
}
