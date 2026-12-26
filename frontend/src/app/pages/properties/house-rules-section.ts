import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  input,
  resource,
  signal,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatTooltipModule } from '@angular/material/tooltip';
import { TranslocoDirective } from '@jsverse/transloco';
import { EmptyState } from '../../core/layout/empty-state';
import { firstValueFrom } from 'rxjs';

import {
  Api,
  HouseRulesDraftResponse,
  HouseRulesVersionResponse,
  deleteHouseRules,
  downloadDocument,
  getHouseRules,
  getHouseRulesDraft,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { confirm } from '../../core/dialog/confirm-dialog';
import { saveFile } from '../../core/files/save-file';
import { formatDate } from '../../core/format';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { HelpLink } from '../../help/help-link';
import { HouseRulesDialog, HouseRulesDialogData } from './house-rules-dialog';
import { dialogSize } from '../../core/dialog/dialog-size';
import { SectionHeader } from '../../core/layout/section-header';

/**
 * Property › Documents › House rules (requirements 079, 173): the versions, newest first; a new version from the
 * form and its edited text, or by revising a version's text; the newest can be deleted.
 */
@Component({
  selector: 'ot-house-rules-section',
  imports: [
    SectionHeader,
    EmptyState,
    HelpLink,
    MatButtonModule,
    MatIconModule,
    MatTooltipModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrl: './property-detail-page.scss',
  template: `
    <section
      class="card"
      data-testid="house-rules"
      *transloco="let t; read: 'houseRules'; currentLang as lang"
    >
      <ot-section-header>
        <div class="ot-title">
          <h2>{{ t('title') }}</h2>
          <ot-help-link chapter="properties" anchor="house-rules" />
        </div>
        @if (canWrite()) {
          <button
            matButton
            type="button"
            [disabled]="busy() || !rules.hasValue()"
            (click)="create()"
            data-testid="house-rules-create"
          >
            <mat-icon>add</mat-icon>
            {{ t(versions().length ? 'newVersion' : 'create') }}
          </button>
        }
      </ot-section-header>
      <p class="hint">{{ t('intro') }}</p>
      @if (versions().length === 0) {
        <ot-empty-state icon="gavel" [text]="t('empty')" data-testid="house-rules-empty" />
      } @else {
        <ul class="versions">
          @for (v of versions(); track v.id; let first = $first) {
            <li [attr.data-testid]="'house-rules-version-' + v.id">
              <span>
                {{ t('validFrom', { date: formatDate(v.validFrom, lang) }) }}
                ·
                <strong>{{ t(v.current ? 'current' : 'earlier') }}</strong>
              </span>
              @if (v.documentId) {
                <button
                  matIconButton
                  type="button"
                  [attr.aria-label]="t('open')"
                  [matTooltip]="t('open')"
                  (click)="open(v)"
                >
                  <mat-icon>picture_as_pdf</mat-icon>
                </button>
              }
              @if (canWrite()) {
                <!-- Requirement 173: a version's text is the start of a new version. -->
                <button
                  matIconButton
                  type="button"
                  [attr.aria-label]="t('revise')"
                  [matTooltip]="t('revise')"
                  [disabled]="busy() || loading()"
                  (click)="revise(v)"
                  [attr.data-testid]="'house-rules-revise-' + v.id"
                >
                  <mat-icon>edit</mat-icon>
                </button>
              }
              @if (first && canWrite()) {
                <!-- Locked until the list is loaded again: a deleted version is still shown until then. -->
                <button
                  matIconButton
                  type="button"
                  [attr.aria-label]="t('delete')"
                  [matTooltip]="t('delete')"
                  [disabled]="busy() || loading()"
                  (click)="remove(v)"
                  data-testid="house-rules-delete"
                >
                  <mat-icon>delete</mat-icon>
                </button>
              }
            </li>
          }
        </ul>
      }
    </section>
  `,
  styles: `
    .versions {
      list-style: none;
      padding: 0;
      margin: 0;
    }
    .versions li {
      display: flex;
      align-items: center;
      gap: var(--ot-space-2);
    }
  `,
})
export class HouseRulesSection {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly feedback = inject(SaveFeedback);
  private readonly currentUser = inject(CurrentUserService);

  readonly propertyId = input.required<number>();
  readonly canEdit = input.required<boolean>();

  protected readonly rules = resource({
    params: () => ({ propertyId: this.propertyId() }),
    loader: ({ params }) => this.api.invoke(getHouseRules, params),
  });
  protected readonly versions = computed(() =>
    this.rules.hasValue() ? this.rules.value().versions : [],
  );
  /** Requirement 079: master data and letters. */
  protected readonly canWrite = computed(
    () => this.canEdit() && this.currentUser.canWriteLetters(),
  );
  protected readonly busy = signal(false);
  protected readonly loading = computed(() => this.rules.isLoading());
  protected readonly formatDate = formatDate;

  protected async create(): Promise<void> {
    await this.edit();
  }

  /** Opens the text of a version to save it, revised, as a new version (requirement 173). */
  protected async revise(version: HouseRulesVersionResponse): Promise<void> {
    this.busy.set(true);
    try {
      const draft = await this.api.invoke(getHouseRulesDraft, {
        propertyId: this.propertyId(),
        versionId: version.id,
      });
      this.busy.set(false);
      await this.edit(draft);
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.rules.reload());
    } finally {
      this.busy.set(false);
    }
  }

  private async edit(draft?: HouseRulesDraftResponse): Promise<void> {
    const rules = this.rules.value();
    if (!rules) {
      return;
    }
    const saved = await firstValueFrom(
      this.dialog
        .open<HouseRulesDialog, HouseRulesDialogData, boolean>(HouseRulesDialog, {
          data: {
            propertyId: this.propertyId(),
            form: rules.form,
            currentFrom: rules.versions[0]?.validFrom,
            ...(draft ? { draft } : {}),
          },
          ...dialogSize('l'),
        })
        .afterClosed(),
    );
    if (saved) {
      this.rules.reload();
    }
  }

  protected async open(version: HouseRulesVersionResponse): Promise<void> {
    try {
      const pdf = await this.api.invoke(downloadDocument, { id: version.documentId! });
      saveFile(pdf as Blob, version.fileName ?? 'Hausordnung.pdf');
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.rules.reload());
    }
  }

  protected async remove(version: HouseRulesVersionResponse): Promise<void> {
    const confirmed = await confirm(this.dialog, {
      titleKey: 'houseRules.deleteTitle',
      messageKey: 'houseRules.deleteMessage',
      confirmKey: 'common.delete',
    });
    if (!confirmed) {
      return;
    }
    this.busy.set(true);
    try {
      await this.api.invoke(deleteHouseRules, {
        propertyId: this.propertyId(),
        versionId: version.id,
      });
      this.feedback.saved();
      this.rules.reload();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.rules.reload());
    } finally {
      this.busy.set(false);
    }
  }
}
