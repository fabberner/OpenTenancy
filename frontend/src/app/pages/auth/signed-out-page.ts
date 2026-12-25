import { ChangeDetectionStrategy, Component, inject, OnInit } from '@angular/core';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { Router } from '@angular/router';

import {
  IDLE_NOTICE_KEY,
  RETURN_KEY,
  SIGNED_OUT_KEY,
  takeSession,
} from '../../core/auth/idle.service';

/**
 * The address Keycloak returns to after a logout. It shows no page of its own (requirement 149, decision 395): it leads
 * straight back to the login, and after logging in again to the page the user was on. After an automatic logout the
 * reason is shown as a message once the user is back (requirement 113).
 */
@Component({
  selector: 'ot-signed-out-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [MatProgressBarModule],
  template: `<mat-progress-bar mode="indeterminate" />`,
})
export class SignedOutPage implements OnInit {
  private readonly router = inject(Router);

  ngOnInit(): void {
    const minutes = takeSession(SIGNED_OUT_KEY);
    if (minutes) {
      write(IDLE_NOTICE_KEY, minutes);
    }
    const returnPath = takeSession(RETURN_KEY);
    const path = returnPath?.startsWith('/') && !returnPath.startsWith('//') ? returnPath : '/';
    // The login guard leads to the login first and back to this path afterwards.
    void this.router.navigateByUrl(path.startsWith('/signed-out') ? '/' : path, {
      replaceUrl: true,
    });
  }
}

function write(key: string, value: string): void {
  try {
    sessionStorage.setItem(key, value);
  } catch {
    // Without storage the message after the next login is left out.
  }
}
