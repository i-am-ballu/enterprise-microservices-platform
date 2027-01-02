import { bootstrapApplication } from '@angular/platform-browser';
import { App } from './app/app';
import { appConfig } from './app/app.config';
import { API_ORIGIN } from './app/core/api';
import { stagingOrigin } from './app/core/staging-origin';

bootstrapApplication(App, {
  providers: [...appConfig.providers, { provide: API_ORIGIN, useValue: stagingOrigin(window.location.origin) }],
}).catch(() => console.error('Staging initialization failed'));
