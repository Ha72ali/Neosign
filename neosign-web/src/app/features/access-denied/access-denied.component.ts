import {
  Component,
  inject,
  effect
} from '@angular/core';

import { Router } from '@angular/router';

import { AuthService } from '../../core/auth/auth.service';

@Component({
  selector: 'app-access-denied',
  standalone: true,
  templateUrl: './access-denied.component.html',
  styleUrl: './access-denied.component.scss'
})
export class AccessDeniedComponent {

  private readonly authService = inject(AuthService);

  private readonly router = inject(Router);

  readonly currentUser = this.authService.currentUser;

  constructor() {

    effect(() => {

      if (!this.authService.isAuthenticated()) {

        void this.router.navigate(['/login'], {
          replaceUrl: true
        });

      }

    });

  }

  logout(): void {

    this.authService.logout();

  }

}
