import { inject } from '@angular/core';

import {
  CanActivateFn,
  CanActivateChildFn,
  Router
} from '@angular/router';

import { AuthService } from './auth.service';

function checkPlatformAccess(returnUrl: string) {

  const authService = inject(AuthService);
  const router = inject(Router);

  const token = authService.getAccessToken();

  if (!token || !authService.isAuthenticated()) {

    return router.createUrlTree(['/login'], {
      queryParams: {
        returnUrl: returnUrl
      }
    });

  }

  if (!authService.isPlatformAdmin()) {

    return router.createUrlTree(['/access-denied']);

  }

  return true;
}

export const platformAdminGuard: CanActivateFn =
  (_route, state) => {

    return checkPlatformAccess(state.url);

  };

export const platformAdminChildGuard: CanActivateChildFn =
  (_route, state) => {

    return checkPlatformAccess(state.url);

  };
