import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  resource,
  signal,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatStepperModule } from '@angular/material/stepper';
import { Router, RouterLink } from '@angular/router';
import { TranslocoDirective } from '@jsverse/transloco';

import { Api, completeSetupStep, finishSetup, getSetup } from '../../api';
import { SessionService } from '../../core/auth/session.service';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { HelpLink } from '../../help/help-link';
import { EmailSettingsSection } from '../settings/email-settings-section';
import { LetterLayoutPage } from '../settings/letter-layout-page';
import { MailboxSettingsSection } from '../settings/mailbox-settings-section';
import { OrganizationSettingsPage } from '../settings/organization-settings-page';
import { UsersPage } from '../settings/users-page';
import { PageHeader } from '../../core/layout/page-header';
import { SETUP_STEPS, SetupStep } from './setup-steps';
import { SetupTemplates } from './setup-templates';

type Step = SetupStep;
export { SETUP_STEPS } from './setup-steps';

/**
 * The setup assistant of a new organization (requirement 154, decisions 406 and 407): organization, users, templates
 * and email, each with the forms of the settings, then the way to the first property. "Next" marks a step as done;
 * "Later" leaves the assistant, which the overview and the organization settings offer again until it is finished.
 */
@Component({
  selector: 'ot-setup-page',
  imports: [
    PageHeader,
    EmailSettingsSection,
    HelpLink,
    LetterLayoutPage,
    MailboxSettingsSection,
    MatButtonModule,
    MatIconModule,
    MatProgressBarModule,
    MatStepperModule,
    OrganizationSettingsPage,
    RouterLink,
    SetupTemplates,
    TranslocoDirective,
    UsersPage,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t; read: 'setup'">
      <ot-page-header>
        <div class="ot-title">
          <h1>{{ t('title') }}</h1>
          <ot-help-link chapter="setup" anchor="steps" />
        </div>
        <ng-container ngProjectAs="[pageHeaderActions]">
          <button matButton type="button" data-testid="setup-later" (click)="later()">
            {{ t('later') }}
          </button>
        </ng-container>
      </ot-page-header>
      <p class="intro">{{ t('intro') }}</p>
      @if (setup.isLoading() || busy()) {
        <mat-progress-bar mode="indeterminate" />
      }
      @if (setup.hasValue()) {
        <mat-stepper
          class="stepper"
          [orientation]="'vertical'"
          [selectedIndex]="startIndex()"
          #stepper
        >
          @for (step of steps; track step; let i = $index) {
            <mat-step [completed]="done(step)" [attr.data-testid]="'setup-step-' + step">
              <ng-template matStepLabel>
                <span [attr.data-testid]="'setup-label-' + step">{{
                  t('steps.' + step + '.title')
                }}</span>
              </ng-template>
              <p class="hint">{{ t('steps.' + step + '.hint') }}</p>
              <div class="ot-setup-step">
                @switch (step) {
                  @case ('ORGANIZATION') {
                    <ot-organization-settings-page [showEmail]="false" [showTransfer]="false" />
                  }
                  @case ('USERS') {
                    <ot-users-page />
                  }
                  @case ('TEMPLATES') {
                    <ot-letter-layout-page />
                    <ot-setup-templates />
                    <p>
                      <a routerLink="/settings/templates">{{ t('steps.TEMPLATES.all') }}</a>
                    </p>
                  }
                  @case ('EMAIL') {
                    <ot-email-settings-section />
                    <p class="hint">{{ t('steps.EMAIL.providers') }}</p>
                    <!-- Requirement 222: connecting a shared mailbox is optional. -->
                    <p class="hint" data-testid="setup-mailbox-hint">
                      {{ t('steps.EMAIL.mailbox') }}
                    </p>
                    <ot-mailbox-settings-section />
                  }
                }
              </div>
              <div class="step-actions">
                <button
                  matButton="filled"
                  type="button"
                  [attr.data-testid]="'setup-next-' + step"
                  (click)="next(step, stepper)"
                >
                  {{ t('next') }}
                </button>
              </div>
            </mat-step>
          }
          <mat-step data-testid="setup-step-DONE">
            <ng-template matStepLabel>{{ t('steps.DONE.title') }}</ng-template>
            <p>{{ t('steps.DONE.hint') }}</p>
            <div class="finish">
              <a
                matButton="filled"
                routerLink="/properties"
                [queryParams]="{ action: 'create' }"
                data-testid="setup-create-property"
                (click)="finish(false)"
              >
                <mat-icon>add_home</mat-icon>{{ t('steps.DONE.createProperty') }}
              </a>
              <a
                matButton="outlined"
                routerLink="/properties"
                [queryParams]="{ action: 'workbook' }"
                data-testid="setup-import-property"
                (click)="finish(false)"
              >
                <mat-icon>upload_file</mat-icon>{{ t('steps.DONE.importProperty') }}
              </a>
              <!-- Requirement 155: the data of another OpenTenancy installation. -->
              <a
                matButton="outlined"
                routerLink="/settings"
                fragment="data"
                data-testid="setup-import-export"
                (click)="finish(false)"
              >
                <mat-icon>unarchive</mat-icon>{{ t('steps.DONE.importExport') }}
              </a>
              <button matButton type="button" data-testid="setup-finish" (click)="finish(true)">
                {{ t('steps.DONE.finish') }}
              </button>
            </div>
          </mat-step>
        </mat-stepper>
      }
    </ng-container>
  `,
  styles: `
    .spacer {
      flex: 1;
    }
    .intro {
      max-width: 48rem;
      color: var(--mat-sys-on-surface-variant);
    }
    .stepper {
      background: transparent;
    }
    .hint {
      margin-top: 0;
      color: var(--mat-sys-on-surface-variant);
    }
    .step-actions,
    .finish {
      display: flex;
      flex-wrap: wrap;
      gap: var(--ot-space-2);
      margin-top: var(--ot-space-4);
    }
    // The settings pages bring their own heading; the step names them already.
    .ot-setup-step ::ng-deep > * > .ot-title,
    .ot-setup-step ::ng-deep > * > .setup-link {
      display: none;
    }
  `,
})
export class SetupPage {
  private readonly api = inject(Api);
  private readonly router = inject(Router);
  private readonly feedback = inject(SaveFeedback);
  private readonly session = inject(SessionService);

  protected readonly steps = SETUP_STEPS;
  protected readonly setup = resource({ loader: () => this.api.invoke(getSetup) });
  protected readonly busy = signal(false);
  private readonly doneSteps = signal<readonly Step[] | null>(null);

  /** Continues with the first step that is not done. */
  protected readonly startIndex = computed(() => {
    const done = this.setup.hasValue() ? this.setup.value().steps : [];
    const open = SETUP_STEPS.findIndex((step) => !done.includes(step));
    return open < 0 ? SETUP_STEPS.length : open;
  });

  protected done(step: Step): boolean {
    const steps = this.doneSteps() ?? (this.setup.hasValue() ? this.setup.value().steps : []);
    return steps.includes(step);
  }

  protected async next(step: Step, stepper: { next(): void }): Promise<void> {
    await this.run(async () => {
      const state = await this.api.invoke(completeSetupStep, { step });
      this.doneSteps.set(state.steps);
      stepper.next();
    });
  }

  protected later(): void {
    void this.router.navigateByUrl('/');
  }

  /** Finishes the assistant; the overview card disappears and it no longer opens by itself. */
  protected async finish(goHome: boolean): Promise<void> {
    await this.run(async () => {
      await this.api.invoke(finishSetup);
      this.session.setSetupPending(false);
      if (goHome) {
        void this.router.navigateByUrl('/');
      }
    });
  }

  private async run(action: () => Promise<void>): Promise<void> {
    this.busy.set(true);
    try {
      await action();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.setup.reload());
    } finally {
      this.busy.set(false);
    }
  }
}
