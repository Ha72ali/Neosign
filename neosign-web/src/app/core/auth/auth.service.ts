import {
  Injectable,
  inject,
  signal,
  computed
} from '@angular/core';

import { HttpClient } from '@angular/common/http';

import {
  Observable,
  defer,
  switchMap,
  map,
  catchError,
  finalize,
  throwError
} from 'rxjs';

import {
  LoginRequest,
  LoginResponse,
  CurrentUserResponse,
  AuthUser
} from '../models/auth.model';

@Injectable({
  providedIn: 'root'
})
export class AuthService {

  private readonly http = inject(HttpClient);

  private readonly loginUrl = '/api/v1/auth/login';

  private readonly currentUserUrl = '/api/v1/auth/me';

  private readonly token = signal<string | null>(null);

  private readonly user = signal<AuthUser | null>(null);

  private expiryTimer: ReturnType<typeof setTimeout> | null = null;

  private sessionVersion = 0;

  private expiresAt = 0;

  readonly currentUser = this.user.asReadonly();

  readonly isAuthenticated = computed(
    () => this.token() !== null && this.user() !== null
  );

  readonly isPlatformAdmin = computed(
    () =>
      this.isAuthenticated() &&
      this.user()?.platformAdmin === true
  );

  login(request: LoginRequest): Observable<LoginResponse> {

    return defer(() => {

      this.logout();

      const attempt = this.sessionVersion;

      let completed = false;

      return this.http.post<LoginResponse>(
        this.loginUrl,
        request
      ).pipe(

        switchMap(response => {

          this.requireCurrentAttempt(attempt);

          this.initializeToken(response.accessToken, attempt);

          return this.http.get<CurrentUserResponse>(
            this.currentUserUrl
          ).pipe(

            map(profile => {

              this.requireCurrentAttempt(attempt);

              if (
                this.token() !== response.accessToken ||
                Date.now() >= this.expiresAt
              ) {
                throw new Error('Session expired.');
              }

              this.validateProfile(profile, response);

              this.user.set({
                userId: profile.userId,
                email: profile.email,
                fullName: profile.fullName,
                platformAdmin: profile.platformAdmin
              });

              completed = true;

              return response;
            })
          );
        }),

        catchError(error => {

          if (this.sessionVersion === attempt) {
            this.logout();
          }

          return throwError(() => error);
        }),

        finalize(() => {

          if (
            !completed &&
            this.sessionVersion === attempt
          ) {
            this.logout();
          }

        })
      );
    });
  }

  private requireCurrentAttempt(attempt: number): void {

    if (this.sessionVersion !== attempt) {
      throw new Error('Authentication attempt cancelled.');
    }

  }

  private validateProfile(
    profile: CurrentUserResponse,
    response: LoginResponse
  ): void {

    if (
      !profile ||
      !Number.isSafeInteger(profile.userId) ||
      profile.userId <= 0 ||
      profile.userId !== response.userId ||
      typeof profile.email !== 'string' ||
      !profile.email.trim() ||
      profile.email !== response.email ||
      typeof profile.fullName !== 'string' ||
      !profile.fullName.trim() ||
      typeof profile.platformAdmin !== 'boolean'
    ) {
      throw new Error('Invalid current-user profile.');
    }

  }

  private initializeToken(
    accessToken: string,
    attempt: number
  ): void {

    if (typeof accessToken !== 'string') {
      throw new Error('Invalid access token.');
    }

    const parts = accessToken.split('.');

    if (parts.length !== 3 || !parts[1]) {
      throw new Error('Invalid access token.');
    }

    const base64 = parts[1]
      .replace(/-/g, '+')
      .replace(/_/g, '/');

    const paddedBase64 = base64.padEnd(
      Math.ceil(base64.length / 4) * 4,
      '='
    );

    const claims = JSON.parse(atob(paddedBase64));

    const expiresAt = Number(claims.exp) * 1000;

    const remainingTime = expiresAt - Date.now();

    if (
      !Number.isFinite(remainingTime) ||
      remainingTime <= 0 ||
      remainingTime > 2147483647
    ) {
      throw new Error('Access token is invalid or expired.');
    }

    this.expiresAt = expiresAt;

    this.token.set(accessToken);

    this.expiryTimer = setTimeout(() => {

      if (this.sessionVersion === attempt) {
        this.logout();
      }

    }, remainingTime);

  }

  getAccessToken(): string | null {

    if (
      this.token() !== null &&
      Date.now() >= this.expiresAt
    ) {
      this.logout();
      return null;
    }

    return this.token();
  }

  logout(): void {

    const previousToken = this.token();
    const shouldRevoke = previousToken !== null && Date.now() < this.expiresAt;

    this.sessionVersion++;

    if (this.expiryTimer !== null) {
      clearTimeout(this.expiryTimer);
      this.expiryTimer = null;
    }

    this.expiresAt = 0;

    this.token.set(null);
    this.user.set(null);

    if (shouldRevoke) {
      this.http.post<void>('/api/v1/auth/logout', null, {
        headers: { Authorization: `Bearer ${previousToken}` }
      }).subscribe({ error: () => { console.warn('Server logout could not be confirmed.'); } });
    }

  }
}
