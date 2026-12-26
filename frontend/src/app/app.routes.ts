import { Routes } from '@angular/router';
import { authGuard, loginPageGuard } from './core/auth/auth.guard';
import { FEATURES } from './features/feature-registry';
import { Shell } from './layout/shell';

const placeholderRoutes: Routes = FEATURES.filter((f) => !f.implemented).map((f) => ({
  path: f.path,
  title: `${f.title} · Job Automation`,
  data: { title: f.title, phase: f.phase, description: f.description },
  loadComponent: () => import('./features/placeholder/placeholder').then((m) => m.Placeholder),
}));

export const routes: Routes = [
  {
    path: 'login',
    title: 'Sign in · Job Automation',
    canActivate: [loginPageGuard],
    loadComponent: () => import('./features/login/login').then((m) => m.Login),
  },
  {
    // Everything else needs a session.
    path: '',
    component: Shell,
    canActivate: [authGuard],
    children: [
      { path: '', pathMatch: 'full', redirectTo: 'dashboard' },
      {
        path: 'dashboard',
        title: 'Dashboard · Job Automation',
        loadComponent: () => import('./features/dashboard/dashboard').then((m) => m.Dashboard),
      },
      {
        path: 'job-discovery',
        title: 'Job Discovery · Job Automation',
        loadComponent: () => import('./features/job-discovery/job-discovery').then((m) => m.JobDiscovery),
      },
      {
        path: 'recommendations',
        title: 'Recommendations · Job Automation',
        loadComponent: () => import('./features/recommendations/recommendations').then((m) => m.Recommendations),
      },
      {
        path: 'job-details',
        title: 'Job Details · Job Automation',
        loadComponent: () => import('./features/job-details/job-details').then((m) => m.JobDetails),
      },
      {
        path: 'job-details/:id',
        title: 'Job Details · Job Automation',
        loadComponent: () => import('./features/job-details/job-details').then((m) => m.JobDetails),
      },
      {
        path: 'watchlist',
        title: 'Company Watchlist · Job Automation',
        loadComponent: () => import('./features/watchlist/watchlist').then((m) => m.Watchlist),
      },
      {
        path: 'scheduler',
        title: 'Scheduler Configuration · Job Automation',
        loadComponent: () => import('./features/scheduler/scheduler').then((m) => m.Scheduler),
      },
      {
        path: 'integration-settings',
        title: 'Integration Settings · Job Automation',
        loadComponent: () => import('./features/integration-settings/integration-settings').then((m) => m.IntegrationSettings),
      },
      {
        path: 'system-logs',
        title: 'System Logs · Job Automation',
        loadComponent: () => import('./features/system-logs/system-logs').then((m) => m.SystemLogs),
      },
      {
        path: 'profile',
        title: 'User Profile · Job Automation',
        loadComponent: () => import('./features/profile/profile').then((m) => m.Profile),
      },
      {
        path: 'skills',
        title: 'Technical Skills · Job Automation',
        loadComponent: () => import('./features/skills/skills').then((m) => m.Skills),
      },
      {
        path: 'preferences',
        title: 'Job Preferences · Job Automation',
        loadComponent: () => import('./features/preferences/preferences').then((m) => m.JobPreferences),
      },
      ...placeholderRoutes,
      {
        path: '**',
        title: 'Not found · Job Automation',
        loadComponent: () => import('./features/not-found/not-found').then((m) => m.NotFound),
      },
    ],
  },
];
