import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  input,
  resource,
  signal,
} from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { MatTooltipModule } from '@angular/material/tooltip';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatTableModule } from '@angular/material/table';
import { TranslocoDirective } from '@jsverse/transloco';

import {
  Api,
  CommunityRequest,
  CommunityResponse,
  createCommunity,
  getPropertyCommunity,
  listCommunityUnits,
  updateCommunity,
} from '../../api';
import { formatDecimal } from '../../core/format';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { validationMessage } from '../../core/forms/validation-messages';
import { HelpLink } from '../../help/help-link';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';
import { SectionHeader } from '../../core/layout/section-header';
import { Notice } from '../../core/layout/notice';

export const VOTING_PRINCIPLES = ['HEAD', 'UNIT', 'SHARE'] as const;

/**
 * The WEG community of a property (requirement 029): switch the property to WEG management, see the units with their
 * co-ownership shares (MEA, kept as allocation values) and owners, and open the community page.
 */
@Component({
  selector: 'ot-community-section',
  imports: [
    MatTooltipModule,
    Notice,
    SectionHeader,
    DATE_PICKER,
    HelpLink,
    MatCheckboxModule,
    ReactiveFormsModule,
    RouterLink,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    MatTableModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrl: '../properties/property-detail-page.scss',
  template: `
    <ng-container *transloco="let t; currentLang as lang">
      @if (community.hasValue() || canEdit()) {
        <section class="card" data-testid="community-section">
          <ot-section-header>
            <div class="ot-title">
              <h2>{{ t('condominium.title') }}</h2>
              <ot-help-link chapter="weg-community" anchor="setup" />
            </div>
            @if (community.hasValue()) {
              <a
                matButton
                [routerLink]="['/communities', community.value().id]"
                data-testid="community-open"
              >
                <mat-icon>open_in_new</mat-icon>{{ t('condominium.open') }}
              </a>
            }
          </ot-section-header>
          @if (community.hasValue()) {
            @let c = community.value();
            <p>
              <strong>{{ c.name }}</strong> · {{ t('condominium.totalShares') }}
              {{ formatDecimal(c.totalShares, lang, 4) }} ·
              {{ t('condominium.principles.' + c.votingPrinciple) }}
            </p>
            <mat-checkbox
              [checked]="c.saleConsentRequired"
              [disabled]="!canEdit() || busy()"
              disabledInteractive
              [matTooltip]="!canEdit() ? t('common.roleMayNotChange') : ''"
              (change)="setSaleConsent(c, $event.checked)"
              data-testid="community-sale-consent"
            >
              {{ t('condominium.saleConsentRequired') }}
            </mat-checkbox>
            @if (units.hasValue()) {
              @if (sharesSum() !== c.totalShares) {
                <ot-notice tone="warning" role="alert" data-testid="community-shares-warning">
                  {{
                    t('condominium.sharesMismatch', { sum: formatDecimal(sharesSum(), lang, 4) })
                  }}
                </ot-notice>
              }
              <table
                mat-table
                class="table"
                [dataSource]="units.value()"
                data-testid="community-units"
              >
                <ng-container matColumnDef="name">
                  <th mat-header-cell *matHeaderCellDef>{{ t('condominium.unit') }}</th>
                  <td mat-cell *matCellDef="let u">{{ u.name }}</td>
                </ng-container>
                <ng-container matColumnDef="share">
                  <th mat-header-cell *matHeaderCellDef class="number">
                    {{ t('condominium.share') }}
                  </th>
                  <td mat-cell *matCellDef="let u" class="number">
                    {{ formatDecimal(u.share, lang, 4) }}
                  </td>
                </ng-container>
                <ng-container matColumnDef="owners">
                  <th mat-header-cell *matHeaderCellDef>{{ t('condominium.owners') }}</th>
                  <td mat-cell *matCellDef="let u">{{ u.owners.join('; ') || '–' }}</td>
                </ng-container>
                <tr mat-header-row *matHeaderRowDef="columns"></tr>
                <tr mat-row *matRowDef="let u; columns: columns"></tr>
              </table>
              <p class="hint">{{ t('condominium.sharesHint') }}</p>
            }
          } @else if (community.error() && !showForm()) {
            <p>
              {{ t('condominium.none') }}
              <button
                matButton
                type="button"
                (click)="showForm.set(true)"
                data-testid="community-setup"
              >
                {{ t('condominium.create') }}
              </button>
            </p>
          } @else if (community.error()) {
            <form class="form" [formGroup]="form" (submit)="$event.preventDefault(); create()">
              <mat-form-field>
                <mat-label>{{ t('condominium.name') }}</mat-label>
                <input matInput formControlName="name" data-testid="community-name" />
                @if (message('name'); as m) {
                  <mat-error>{{ t(m.key, m.params) }}</mat-error>
                }
              </mat-form-field>
              <mat-form-field>
                <mat-label>{{ t('condominium.totalShares') }}</mat-label>
                <input
                  matInput
                  type="number"
                  min="0"
                  formControlName="totalShares"
                  data-testid="community-total"
                />
              </mat-form-field>
              <mat-form-field>
                <mat-label>{{ t('condominium.votingPrinciple') }}</mat-label>
                <mat-select formControlName="votingPrinciple">
                  @for (p of principles; track p) {
                    <mat-option [value]="p">{{ t('condominium.principles.' + p) }}</mat-option>
                  }
                </mat-select>
              </mat-form-field>
              <mat-form-field>
                <mat-label>{{ t('condominium.managementStart') }}</mat-label>
                <input
                  [matDatepicker]="pickerManagementstart"
                  matInput
                  formControlName="managementStart"
                />
                <mat-datepicker-toggle matIconSuffix [for]="pickerManagementstart" />
                <mat-datepicker #pickerManagementstart />
              </mat-form-field>
              <mat-checkbox formControlName="saleConsentRequired">
                {{ t('condominium.saleConsentRequired') }}
              </mat-checkbox>
              <div>
                <button
                  matButton="filled"
                  type="submit"
                  data-testid="community-create"
                  [disabled]="busy()"
                >
                  {{ t('condominium.create') }}
                </button>
              </div>
            </form>
          }
        </section>
      }
    </ng-container>
  `,
  styles: `
    .form {
      display: flex;
      flex-wrap: wrap;
      gap: var(--ot-space-2);
      align-items: baseline;
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
    }
  `,
})
export class CommunitySection {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);

  readonly propertyId = input.required<number>();
  readonly propertyName = input('');
  /** CONDOMINIUM_WRITE on a property that is not archived. */
  readonly canEdit = input.required<boolean>();

  protected readonly columns = ['name', 'share', 'owners'];
  protected readonly principles = VOTING_PRINCIPLES;
  protected readonly formatDecimal = formatDecimal;
  protected readonly busy = signal(false);
  protected readonly showForm = signal(false);
  protected readonly community = resource({
    params: () => ({ propertyId: this.propertyId() }),
    loader: ({ params }) => this.api.invoke(getPropertyCommunity, params),
  });
  protected readonly units = resource({
    params: () => (this.community.hasValue() ? { id: this.community.value().id } : undefined),
    loader: ({ params }) => this.api.invoke(listCommunityUnits, params),
  });
  protected readonly sharesSum = computed(() =>
    this.units.hasValue() ? this.units.value().reduce((sum, u) => sum + (u.share ?? 0), 0) : 0,
  );
  protected readonly form = new FormGroup({
    name: new FormControl('', {
      nonNullable: true,
      validators: [Validators.required, Validators.maxLength(200)],
    }),
    totalShares: new FormControl<number | null>(1000, [
      Validators.required,
      Validators.min(0.0001),
    ]),
    votingPrinciple: new FormControl<CommunityRequest['votingPrinciple']>('HEAD', {
      nonNullable: true,
    }),
    managementStart: new FormControl('', { nonNullable: true }),
    saleConsentRequired: new FormControl(false, { nonNullable: true }),
  });

  protected message(field: 'name') {
    const c = this.form.controls[field];
    return c.touched ? validationMessage(c.errors) : null;
  }

  /** "Sale needs the administrator's consent (§ 12 WEG)" (requirement 063). */
  protected async setSaleConsent(c: CommunityResponse, required: boolean): Promise<void> {
    this.busy.set(true);
    try {
      this.community.set(
        await this.api.invoke(updateCommunity, {
          id: c.id,
          body: {
            name: c.name,
            totalShares: c.totalShares,
            votingPrinciple: c.votingPrinciple,
            ...(c.managementStart ? { managementStart: c.managementStart } : {}),
            ...(c.managementEnd ? { managementEnd: c.managementEnd } : {}),
            saleConsentRequired: required,
            version: c.version,
          },
        }),
      );
      this.feedback.saved();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.community.reload());
    } finally {
      this.busy.set(false);
    }
  }

  protected async create(): Promise<void> {
    if (!this.form.controls.name.value && this.propertyName()) {
      this.form.controls.name.setValue(`WEG ${this.propertyName()}`);
    }
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const v = this.form.getRawValue();
    this.busy.set(true);
    try {
      const created = await this.api.invoke(createCommunity, {
        propertyId: this.propertyId(),
        body: {
          name: v.name.trim(),
          totalShares: v.totalShares!,
          votingPrinciple: v.votingPrinciple,
          ...(v.managementStart ? { managementStart: v.managementStart } : {}),
          saleConsentRequired: v.saleConsentRequired,
        },
      });
      this.community.set(created);
      this.feedback.saved();
    } catch (error) {
      this.feedback.failed(error, this.form, () => this.community.reload());
    } finally {
      this.busy.set(false);
    }
  }
}
