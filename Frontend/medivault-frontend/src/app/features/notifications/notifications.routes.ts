import { Routes } from '@angular/router';

export const NOTIFICATIONS_ROUTES: Routes = [
  {
    path: '',
    data: { title: 'Centre de notifications' },
    loadComponent: () => import('./notifications-page').then(m => m.NotificationsPage)
  }
];
