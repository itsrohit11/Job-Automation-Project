import { ApplicationConfig, ErrorHandler, provideBrowserGlobalErrorListeners } from '@angular/core';
import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { provideRouter, withComponentInputBinding } from '@angular/router';
import { routes } from './app.routes';
import { authInterceptor } from './core/auth/auth.interceptor';
import { GlobalErrorHandler } from './core/global-error-handler';
import { correlationIdInterceptor, errorInterceptor } from './core/http-interceptors';

export const appConfig: ApplicationConfig = {
  providers: [
    provideBrowserGlobalErrorListeners(),
    provideRouter(routes, withComponentInputBinding()),
    // Order matters: the error interceptor wraps the auth interceptor, so a 401 that is fixed by refreshing
    // the token and repeating the request never reaches it (no error toast for a successful retry).
    provideHttpClient(withInterceptors([correlationIdInterceptor, errorInterceptor, authInterceptor])),
    { provide: ErrorHandler, useClass: GlobalErrorHandler },
  ],
};
