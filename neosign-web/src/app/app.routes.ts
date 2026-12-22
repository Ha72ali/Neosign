import { Routes } from '@angular/router';

import { authGuard } from './core/auth/auth.guard';

import {
  platformAdminGuard,
  platformAdminChildGuard
} from './core/auth/platform-admin.guard';

export const routes: Routes = [

  {
    path: '',
    redirectTo: 'login',
    pathMatch: 'full'
  },

  {
    path: 'login',

    loadComponent: () =>
      import('./features/login/login.component')
        .then(m => m.LoginComponent)
  },

  {
    path: 'access-denied',

    canActivate: [authGuard],

    loadComponent: () =>
      import('./features/access-denied/access-denied.component')
        .then(m => m.AccessDeniedComponent)
  },

  {
    path: 'workspace',

    canActivate: [authGuard],

    loadComponent: () =>
      import('./features/workspace/workspace.component')
        .then(m => m.WorkspaceComponent)
  },

  {
    path: 'platform-admin',

    canActivate: [authGuard, platformAdminGuard],

    canActivateChild: [platformAdminChildGuard],

    loadComponent: () =>
      import('./layouts/platform-admin/platform-admin-layout.component')
        .then(m => m.PlatformAdminLayoutComponent),

    children: [

      {
        path: '',
        pathMatch: 'full',

        loadComponent: () =>
          import('./features/platform-admin/platform-admin.component')
            .then(m => m.PlatformAdminComponent)
      },

      {
        path: 'roles',

        loadComponent: () =>
          import('./features/platform-admin/roles/role-management.component')
            .then(m => m.RoleManagementComponent)
      },

      {
        path: 'users',

        loadComponent: () =>
          import('./features/platform-admin/users/user-list.component')
            .then(m => m.UserListComponent)
      },

      {
        path: 'tenants',

        loadComponent: () =>
          import('./features/platform-admin/tenants/tenant-list.component')
            .then(m => m.TenantListComponent)
      }

    ]
  },

  {path:'guest-sign',loadComponent:()=>import('./features/workspace/guest-sign.component').then(m=>m.GuestSignComponent)},
  {
    path: '**',
    redirectTo: 'login'
  }

];
