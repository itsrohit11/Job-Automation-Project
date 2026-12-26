import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { map } from 'rxjs';
import { AuthService } from './auth.service';

/** Protects the whole application shell: everything except /login needs a session. */
export const authGuard: CanActivateFn = (_route, state) => {
  const router = inject(Router);
  return inject(AuthService)
    .restoreSession()
    .pipe(map((ok) => ok || router.createUrlTree(['/login'], { queryParams: state.url === '/' ? {} : { returnUrl: state.url } })));
};

/** Keeps signed-in users away from the login page. */
export const loginPageGuard: CanActivateFn = () => {
  const router = inject(Router);
  return inject(AuthService)
    .restoreSession()
    .pipe(map((ok) => (ok ? router.createUrlTree(['/']) : true)));
};
