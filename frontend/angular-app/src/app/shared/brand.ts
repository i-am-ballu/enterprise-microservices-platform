import { Component } from '@angular/core';

@Component({
  selector: 'app-brand',
  template: '<img src="/resolve.svg" width="38" height="38" alt="" /><span>Resolve<b>AI</b></span>',
  styles: [
    `
      :host {
        display: inline-flex;
        align-items: center;
        gap: 0.64rem;
        font-size: 1.55rem;
        font-weight: 740;
        letter-spacing: -0.055em;
        color: #102d38;
      }
      b {
        color: var(--teal);
        font-weight: inherit;
      }
    `,
  ],
})
export class Brand {}
