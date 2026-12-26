import { Component, input } from '@angular/core';

const paths = {
  user: 'M16 8a4 4 0 1 1-8 0a4 4 0 0 1 8 0M4.5 21v-1a6 6 0 0 1 6-5h3a6 6 0 0 1 6 5v1',
  lock: 'M7 10V7a5 5 0 0 1 10 0v3M6 10h12a2 2 0 0 1 2 2v7a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2v-7a2 2 0 0 1 2-2M12 14v3',
  eye: 'M2 12Q12-4 22 12Q12 28 2 12ZM15 12a3 3 0 1 1-6 0a3 3 0 0 1 6 0',
  hidden: 'M3 3l18 18M9 5q7-2 13 7l-3 4M6 7l-4 5q6 10 15 6M10 10q-3 5 4 4',
  arrow: 'M4 12h16m-6-6 6 6-6 6',
  shield: 'M12 2 4 5v6q0 7 8 11 8-4 8-11V5zM8.5 12l2.5 2.5 5-5',
  home: 'M3 3h7v7H3zM14 3h7v7h-7zM3 14h7v7H3zM14 14h7v7h-7z',
  box: 'M12 2 2 7v10l10 5 10-5V7zM2 7l10 5 10-5M12 12v10M7 4.5l10 5',
  warehouse: 'M2 21V8l10-5 10 5v13M6 21V11h12v10M6 15h12M6 19h12',
  invoice: 'M5 3h14v18l-3.5-2-3.5 2-3.5-2L5 21zM9 8h6m-6 4h6',
  logout: 'M10 4H4v16h6M9 12h12m-5-5 5 5-5 5',
  menu: 'M3 6h18M3 12h18M3 18h18',
  close: 'M5 5l14 14M19 5 5 19',
  alert: 'M22 12a10 10 0 1 1-20 0a10 10 0 1 1 20 0M12 7v6m0 3v.2',
};

@Component({
  selector: 'app-icon',
  host: { 'aria-hidden': 'true' },
  template: `<svg
    viewBox="0 0 24 24"
    fill="none"
    stroke="currentColor"
    stroke-width="1.75"
    stroke-linecap="round"
    stroke-linejoin="round"
  >
    <path [attr.d]="paths[name()]" />
  </svg>`,
  styles: [
    ':host,svg{display:block;width:1.25rem;height:1.25rem;flex:none}svg{width:100%;height:100%}',
  ],
})
export class Icon {
  protected readonly paths = paths;
  readonly name = input.required<keyof typeof paths>();
}
