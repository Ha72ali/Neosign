import {
  Component,
  inject,
  effect,
  signal
} from '@angular/core';

import {
  Router,
  RouterOutlet,
  RouterLink,
  RouterLinkActive
} from '@angular/router';

import { AuthService } from '../../core/auth/auth.service';
import { IconComponent } from '../../shared/ui/icon.component';

@Component({
  selector: 'app-platform-admin-layout',
  standalone: true,
  imports: [
    RouterOutlet,
    RouterLink,
    RouterLinkActive,
    IconComponent
  ],
  templateUrl: './platform-admin-layout.component.html',
  styleUrl: './platform-admin-layout.component.scss'
})
export class PlatformAdminLayoutComponent {

  private readonly authService = inject(AuthService);

  private readonly router = inject(Router);

  readonly currentUser = this.authService.currentUser;

  readonly sidebarCollapsed = signal(false);

  constructor() {

    effect(() => {

      if (!this.authService.isAuthenticated()) {

        void this.router.navigate(['/login'], {
          replaceUrl: true
        });

        return;
      }

      if (!this.authService.isPlatformAdmin()) {

        void this.router.navigate(['/access-denied'], {
          replaceUrl: true
        });

      }

    });

  }

  toggleSidebar(): void {

    this.sidebarCollapsed.update(value => !value);

  }

  logout(): void {

    this.authService.logout();

  }

}
