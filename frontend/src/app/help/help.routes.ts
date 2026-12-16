import { SecurityContext } from '@angular/core';
import { Routes } from '@angular/router';
import { SANITIZE, provideMarkdown } from 'ngx-markdown';

import { HelpPage } from './help-page';

/**
 * Routes of a help area (requirement 033). The Markdown renderer is provided here, so it is part of the lazily
 * loaded help chunk: plain Markdown, sanitized by Angular, without Mermaid, KaTeX or Prism (ADR-022).
 */
export const helpRoutes: Routes = [
  {
    path: '',
    providers: [
      provideMarkdown({ sanitize: { provide: SANITIZE, useValue: SecurityContext.HTML } }),
    ],
    children: [
      { path: '', component: HelpPage },
      // Third-party licenses (requirement 050), before the chapters.
      {
        path: 'licenses',
        loadComponent: () => import('./licenses-page').then((m) => m.LicensesPage),
      },
      { path: ':chapter', component: HelpPage },
    ],
  },
];
