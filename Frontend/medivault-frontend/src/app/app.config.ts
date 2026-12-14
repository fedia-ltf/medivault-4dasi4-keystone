import { ApplicationConfig, provideBrowserGlobalErrorListeners, provideZoneChangeDetection } from '@angular/core';
import { provideRouter, withInMemoryScrolling, withViewTransitions } from '@angular/router';
import { provideHttpClient, withFetch, withInterceptors } from '@angular/common/http';
import { authInterceptor } from './core/auth.interceptor';
import { gatewayInterceptor } from './core/gateway.interceptor';

import { routes } from './app.routes';

export const appConfig: ApplicationConfig = {
  providers: [
    provideBrowserGlobalErrorListeners(),
    provideZoneChangeDetection({ eventCoalescing: true }),
    // withViewTransitions : fondu élégant entre les pages
    provideRouter(
      routes,
      withViewTransitions(),
      withInMemoryScrolling({ scrollPositionRestoration: 'top', anchorScrolling: 'enabled' })
    ),
    // authInterceptor ajoute le jeton Keycloak (Authorization: Bearer) et l'identité (X-User-Id, X-User-Role) aux appels de l'API,
    // puis gatewayInterceptor les envoie à la Gateway (http://localhost:9000) : visible dans Inspecter > Réseau
    provideHttpClient(withFetch(), withInterceptors([authInterceptor, gatewayInterceptor]))
  ]
};
