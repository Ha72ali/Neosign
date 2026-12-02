
import { Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { HttpErrorResponse } from '@angular/common/http';
import { Router } from '@angular/router';
import { finalize } from 'rxjs';

import { AuthService } from '../../core/auth/auth.service';

@Component({
  selector: 'app-login',
  standalone: true,
  imports: [FormsModule],
  templateUrl: './login.component.html',
  styleUrl: './login.component.scss'
})
export class LoginComponent {

  private readonly authService = inject(AuthService);
  private readonly router = inject(Router);

  email = '';
  password = '';

  readonly loading = signal(false);
  readonly error = signal('');
  readonly showPassword = signal(false);

  login(): void {

    if (this.loading()) {
      return;
    }

    if (!this.email.trim() || !this.password) {
      this.error.set('Email and password are required.');
      return;
    }

    this.error.set('');
    this.loading.set(true);

    this.authService.login({
      email: this.email.trim(),
      password: this.password
    }).pipe(
      finalize(() => this.loading.set(false))
    ).subscribe({
      next: () => {
        this.password = '';
        const destination = this.authService.isPlatformAdmin()
          ? '/platform-admin'
          : '/access-denied';

        void this.router.navigate([destination], {
          replaceUrl: true
        });
      },
      error: (err: unknown) => {

        if (err instanceof HttpErrorResponse) {

          switch (err.status) {
            case 400:
              this.error.set('Please enter valid credentials.');
              break;

            case 401:
              this.error.set('Invalid email or password.');
              break;

            case 403:
              this.error.set('Access denied. Contact your administrator.');
              break;

            case 429:
              this.error.set('Too many login attempts. Try again later.');
              break;

            case 0:
              this.error.set('Unable to connect to the server.');
              break;

            default:
              this.error.set('Login failed. Please try again.');
          }

        } else {
          this.error.set('Unable to initialize your session.');
        }
      }
    });
  }

  togglePassword(): void {
    this.showPassword.update(value => !value);
  }
}

