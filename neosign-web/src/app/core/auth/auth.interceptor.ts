
import { inject } from '@angular/core';

import {
  HttpInterceptorFn,
  HttpErrorResponse
} from '@angular/common/http';

import { catchError, throwError } from 'rxjs';

import { AuthService } from './auth.service';

export const authInterceptor: HttpInterceptorFn = (req, next) => {

  // Only attach credentials to NeoSign API requests.
  if (!req.url.startsWith('/api/v1/')) {
    return next(req);
  }

  // Login requests do not require an access token.
  if (req.url === '/api/v1/auth/login') {
    return next(req);
  }

  const authService = inject(AuthService);

  const token = authService.getAccessToken();

  const authRequest = token
    ? req.clone({
        setHeaders: {
          Authorization: `Bearer ${token}`
        }
      })
    : req;

  return next(authRequest).pipe(
    catchError((error: HttpErrorResponse) => {

      if (
        error.status === 401 &&
        token &&
        authService.getAccessToken() === token
      ) {
        authService.logout();
      }

      return throwError(() => error);
    })
  );
};
