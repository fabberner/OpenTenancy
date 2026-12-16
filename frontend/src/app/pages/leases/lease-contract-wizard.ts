import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatRadioModule } from '@angular/material/radio';
import { MatSelectModule } from '@angular/material/select';
import { MatTooltipModule } from '@angular/material/tooltip';
import { TranslocoDirective } from '@jsverse/transloco';

import { openFile } from '../../core/files/save-file';
import {
  Api,
  LeaseContractDraftResponse,
  LeaseContractRequest,
  LeaseContractResponse,
  createLeaseContract,
  previewLeaseContract,
} from '../../api';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { formatMoney } from '../../core/format';
import { Notice } from '../../core/layout/notice';
import { EmptyState } from '../../core/layout/empty-state';

export interface LeaseContractWizardData {
  readonly leaseId: number;
  readonly draft: LeaseContractDraftResponse;
}

type Clause = NonNullable<LeaseContractRequest['clauses']>[number];
type ConditionState = 'RENOVATED' | 'PARTLY_RENOVATED' | 'NOT_RENOVATED';
type FixedTermReason = NonNullable<LeaseContractRequest['fixedTermReason']>;

interface KeyDraft {
  kind: string;
  count: number;
}

const STEPS = ['check', 'clauses', 'condition', 'attachments'] as const;

/**
 * Creates the lease contract (requirement 065): check the data and its gaps, choose the optional clauses, describe
 * the condition and the keys, choose attachments and the translation; preview and create.
 */
@Component({
  selector: 'ot-lease-contract-wizard',
  imports: [
    EmptyState,
    Notice,
    MatTooltipModule,
    FormsModule,
    MatButtonModule,
    MatCheckboxModule,
    MatDialogModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatRadioModule,
    MatSelectModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrl: './lease-dialogs.scss',
  template: `
    <ng-container *transloco="let t; currentLang as lang">
      <h2 mat-dialog-title>{{ t('contracts.wizard.title') }}</h2>
      <mat-dialog-content class="content">
        <ol class="steps" data-testid="contract-steps">
          @for (s of steps; track s; let i = $index) {
            <li [class.active]="step() === i" [class.done]="step() > i">
              {{ i + 1 }}. {{ t('contracts.steps.' + s) }}
            </li>
          }
        </ol>
        @if (d.jurisdiction !== 'DE') {
          <ot-notice tone="warning" icon="gavel" data-testid="contract-framework"
            >{{ t('contracts.framework') }}
          </ot-notice>
        }

        @switch (steps[step()]) {
          @case ('check') {
            @if (d.gaps.length) {
              <ul class="gaps" data-testid="contract-gaps">
                @for (g of d.gaps; track g) {
                  <li class="error">{{ t('contracts.gaps.' + g) }}</li>
                }
              </ul>
            }
            <dl class="facts" data-testid="contract-facts">
              <dt>{{ t('contracts.fields.landlords') }}</dt>
              <dd>
                @for (p of d.landlords; track $index) {
                  <div>
                    {{ p.name }}
                    @if (p.address) {
                      , {{ p.address }}
                    }
                  </div>
                }
              </dd>
              <dt>{{ t('contracts.fields.tenants') }}</dt>
              <dd>
                @for (p of d.tenants; track $index) {
                  <div>
                    {{ p.name }}
                    @if (p.address) {
                      , {{ p.address }}
                    }
                  </div>
                }
              </dd>
              <dt>{{ t('contracts.fields.units') }}</dt>
              <dd>
                @for (u of d.units; track $index) {
                  <div>
                    {{ u.name }}
                    @if (u.areaSqm) {
                      , {{ u.areaSqm }} m²
                    }
                    @if (u.floor) {
                      , {{ u.floor }}
                    }
                  </div>
                }
              </dd>
            </dl>
            <p class="hint">{{ t('contracts.wizard.checkHint') }}</p>
          }
          @case ('clauses') {
            @if (d.clauses.length === 0) {
              <ot-empty-state [text]="t('contracts.wizard.noClauses')" />
            }
            @for (c of d.clauses; track c.clause) {
              <div class="clause">
                <mat-checkbox
                  [checked]="!c.optional || chosen().has(c.clause)"
                  [disabled]="
                    !c.optional || (c.clause === 'COSMETIC_REPAIRS' && state() !== 'RENOVATED')
                  "
                  disabledInteractive
                  [matTooltip]="
                    !c.optional
                      ? t('contracts.wizard.requiredClause')
                      : c.clause === 'COSMETIC_REPAIRS' && state() !== 'RENOVATED'
                        ? t('contracts.wizard.cosmeticNeedsRenovated')
                        : ''
                  "
                  (change)="toggle(c.clause, $event.checked)"
                  [attr.data-testid]="'contract-clause-' + c.clause"
                >
                  {{ t('contracts.clauses.' + c.clause + '.name') }}
                </mat-checkbox>
                <div class="hint">
                  {{ t('contracts.clauses.' + c.clause + '.hint') }}
                  @if (c.clause === 'COSMETIC_REPAIRS' && state() !== 'RENOVATED') {
                    {{ t('contracts.wizard.cosmeticNeedsRenovated') }}
                  }
                </div>
                @if (c.clause === 'FIXED_TERM') {
                  <mat-form-field>
                    <mat-label>{{ t('contracts.fields.fixedTermReason') }}</mat-label>
                    <mat-select
                      [ngModel]="fixedTermReason()"
                      (ngModelChange)="fixedTermReason.set($event)"
                      required
                      data-testid="contract-fixed-term-reason"
                    >
                      @for (r of reasons; track r) {
                        <mat-option [value]="r">{{ t('contracts.reasons.' + r) }}</mat-option>
                      }
                    </mat-select>
                  </mat-form-field>
                }
                @if (c.clause === 'SMALL_REPAIRS' && chosen().has('SMALL_REPAIRS')) {
                  <mat-form-field>
                    <mat-label>{{ t('contracts.fields.smallRepairLimit') }}</mat-label>
                    <input
                      matInput
                      type="number"
                      min="1"
                      step="0.01"
                      [ngModel]="smallRepairLimit()"
                      (ngModelChange)="smallRepairLimit.set($event)"
                      data-testid="contract-small-repair-limit"
                    />
                    <span matTextSuffix>€</span>
                    <mat-hint>{{ t('contracts.wizard.smallRepairHint') }}</mat-hint>
                  </mat-form-field>
                }
              </div>
            }
          }
          @case ('condition') {
            <mat-radio-group
              [ngModel]="state()"
              (ngModelChange)="setState($event)"
              [attr.aria-label]="t('contracts.fields.condition')"
              data-testid="contract-condition-state"
            >
              @for (s of states; track s) {
                <mat-radio-button [value]="s" [attr.data-testid]="'contract-condition-' + s">
                  {{ t('contracts.states.' + s) }}
                </mat-radio-button>
              }
            </mat-radio-group>
            <mat-form-field>
              <mat-label>{{ t('contracts.fields.conditionText') }}</mat-label>
              <textarea
                matInput
                rows="2"
                maxlength="2000"
                [ngModel]="conditionText()"
                (ngModelChange)="conditionText.set($event)"
                data-testid="contract-condition-text"
              ></textarea>
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('contracts.fields.equipment') }}</mat-label>
              <textarea
                matInput
                rows="3"
                [ngModel]="equipmentText()"
                (ngModelChange)="equipmentText.set($event)"
                data-testid="contract-equipment"
              ></textarea>
              <mat-hint>{{ t('contracts.wizard.equipmentHint') }}</mat-hint>
            </mat-form-field>
            <p class="label">{{ t('contracts.fields.keys') }}</p>
            @for (k of keys(); track $index; let i = $index) {
              <div class="row">
                <mat-form-field>
                  <mat-label>{{ t('contracts.fields.keyKind') }}</mat-label>
                  <input
                    matInput
                    [ngModel]="k.kind"
                    (ngModelChange)="setKey(i, { kind: $event, count: k.count })"
                    [attr.data-testid]="'contract-key-kind-' + i"
                  />
                </mat-form-field>
                <mat-form-field class="count">
                  <mat-label>{{ t('contracts.fields.keyCount') }}</mat-label>
                  <input
                    matInput
                    type="number"
                    min="1"
                    max="99"
                    [ngModel]="k.count"
                    (ngModelChange)="setKey(i, { kind: k.kind, count: $event })"
                  />
                </mat-form-field>
                <button
                  matIconButton
                  type="button"
                  [attr.aria-label]="t('common.delete')"
                  [matTooltip]="t('common.delete')"
                  (click)="removeKey(i)"
                >
                  <mat-icon>delete</mat-icon>
                </button>
              </div>
            }
            <button matButton type="button" data-testid="contract-key-add" (click)="addKey()">
              <mat-icon>add</mat-icon>{{ t('contracts.wizard.addKey') }}
            </button>
          }
          @case ('attachments') {
            @if (d.attachments.length === 0) {
              <ot-empty-state [text]="t('contracts.wizard.noAttachments')" />
            }
            @for (a of d.attachments; track a.documentId) {
              <div>
                <mat-checkbox
                  [checked]="attachments().has(a.documentId)"
                  [disabled]="!a.pdf"
                  disabledInteractive
                  [matTooltip]="!a.pdf ? t('contracts.wizard.onlyPdf') : ''"
                  (change)="toggleAttachment(a.documentId, $event.checked)"
                  [attr.data-testid]="'contract-attachment-' + a.documentId"
                >
                  {{ t('contracts.attachmentCategories.' + a.category) }}: {{ a.fileName }}
                </mat-checkbox>
                @if (!a.pdf) {
                  <span class="hint">{{ t('contracts.wizard.onlyPdf') }}</span>
                }
              </div>
            }
            @if (d.jurisdiction === 'DE') {
              <mat-checkbox
                [checked]="translation()"
                (change)="translation.set($event.checked)"
                data-testid="contract-translation"
              >
                {{ t('contracts.fields.translation') }}
              </mat-checkbox>
              <p class="hint">{{ t('contracts.wizard.translationHint') }}</p>
            }
            <p class="hint">
              {{
                t('contracts.wizard.depositLimit', { amount: formatMoney(d.depositLimit, lang) })
              }}
            </p>
          }
        }
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button matButton type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
        @if (step() > 0) {
          <button
            matButton
            type="button"
            data-testid="contract-back"
            (click)="step.set(step() - 1)"
          >
            {{ t('contracts.wizard.back') }}
          </button>
        }
        @if (step() < steps.length - 1) {
          <button
            matButton="tonal"
            type="button"
            data-testid="contract-next"
            [disabled]="d.gaps.length > 0 || !stepValid()"
            disabledInteractive
            [matTooltip]="d.gaps.length > 0 ? t('contracts.wizard.gapsFirst') : ''"
            (click)="step.set(step() + 1)"
          >
            {{ t('contracts.wizard.next') }}
          </button>
        } @else {
          <button
            matButton
            type="button"
            data-testid="contract-preview"
            [disabled]="busy()"
            (click)="preview()"
          >
            <mat-icon>visibility</mat-icon>{{ t('contracts.wizard.preview') }}
          </button>
          <button
            matButton="filled"
            type="button"
            data-testid="contract-create"
            [disabled]="busy()"
            (click)="create()"
          >
            {{ t('contracts.wizard.create') }}
          </button>
        }
      </mat-dialog-actions>
    </ng-container>
  `,
  styles: `
    .steps {
      display: flex;
      flex-wrap: wrap;
      gap: var(--ot-space-2) var(--ot-space-4);
      list-style: none;
      padding: 0;
      margin: 0 0 var(--ot-space-4);
      color: var(--mat-sys-on-surface-variant);
    }
    .steps .active {
      color: var(--mat-sys-primary);
      font-weight: 600;
    }
    .facts dt {
      font-weight: 600;
      margin-top: var(--ot-space-2);
    }
    .facts dd {
      margin: 0;
    }
    .clause {
      margin-bottom: var(--ot-space-3);
    }
    .clause .hint {
      margin-left: 2.5rem;
    }
    .row {
      display: flex;
      gap: var(--ot-space-2);
      align-items: center;
    }
    .count {
      width: 6rem;
    }
    .gaps {
      padding-left: 1.25rem;
    }
  `,
})
export class LeaseContractWizard {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly dialogRef =
    inject<MatDialogRef<LeaseContractWizard, LeaseContractResponse>>(MatDialogRef);
  protected readonly data = inject<LeaseContractWizardData>(MAT_DIALOG_DATA);
  protected readonly d = this.data.draft;

  protected readonly steps = STEPS;
  protected readonly states: readonly ConditionState[] = [
    'RENOVATED',
    'PARTLY_RENOVATED',
    'NOT_RENOVATED',
  ];
  protected readonly reasons: readonly FixedTermReason[] = ['OWN_USE', 'MODERNIZATION', 'STAFF'];
  protected readonly formatMoney = formatMoney;

  protected readonly step = signal(0);
  protected readonly busy = signal(false);
  protected readonly chosen = signal<ReadonlySet<Clause>>(
    new Set(this.d.clauses.filter((c) => c.optional && c.chosenByDefault).map((c) => c.clause)),
  );
  protected readonly fixedTermReason = signal<FixedTermReason | null>(null);
  protected readonly smallRepairLimit = signal<number>(this.d.smallRepairDefault);
  protected readonly state = signal<ConditionState | null>(null);
  protected readonly conditionText = signal('');
  protected readonly equipmentText = signal(this.d.equipment.join('\n'));
  protected readonly keys = signal<readonly KeyDraft[]>([]);
  /** The current house rules (the newest document of the category) are preselected (requirement 079). */
  protected readonly attachments = signal<ReadonlySet<number>>(
    new Set(
      this.d.attachments
        .filter((a) => a.category === 'HOUSE_RULES')
        .slice(0, 1)
        .map((a) => a.documentId),
    ),
  );
  protected readonly translation = signal(false);

  /** The clauses step needs the reason of a fixed term (§ 575 BGB). */
  protected readonly stepValid = computed(() => {
    if (STEPS[this.step()] !== 'clauses') {
      return true;
    }
    const fixed = this.d.clauses.some((c) => c.clause === 'FIXED_TERM');
    return !fixed || this.fixedTermReason() !== null;
  });

  protected toggle(clause: Clause, checked: boolean): void {
    const next = new Set(this.chosen());
    if (checked) {
      next.add(clause);
    } else {
      next.delete(clause);
    }
    this.chosen.set(next);
  }

  protected setState(state: ConditionState): void {
    this.state.set(state);
    if (state !== 'RENOVATED') {
      this.toggle('COSMETIC_REPAIRS', false);
    }
  }

  protected toggleAttachment(id: number, checked: boolean): void {
    const next = new Set(this.attachments());
    if (checked) {
      next.add(id);
    } else {
      next.delete(id);
    }
    this.attachments.set(next);
  }

  protected addKey(): void {
    this.keys.set([...this.keys(), { kind: '', count: 1 }]);
  }

  protected setKey(index: number, key: KeyDraft): void {
    this.keys.set(this.keys().map((k, i) => (i === index ? key : k)));
  }

  protected removeKey(index: number): void {
    this.keys.set(this.keys().filter((_, i) => i !== index));
  }

  /** The request of the wizard's choices. */
  request(): LeaseContractRequest {
    const equipment = this.equipmentText()
      .split('\n')
      .map((e) => e.trim())
      .filter((e) => e.length > 0);
    const keys = this.keys()
      .filter((k) => k.kind.trim().length > 0 && k.count > 0)
      .map((k) => ({ kind: k.kind.trim(), count: Number(k.count) }));
    return {
      clauses: [...this.chosen()],
      ...(this.fixedTermReason() ? { fixedTermReason: this.fixedTermReason()! } : {}),
      condition: {
        ...(this.state() ? { state: this.state()! } : {}),
        ...(this.conditionText().trim() ? { text: this.conditionText().trim() } : {}),
        equipment,
        keys,
      },
      ...(this.chosen().has('SMALL_REPAIRS') ? { smallRepairLimit: this.smallRepairLimit() } : {}),
      attachmentIds: [...this.attachments()],
      translation: this.translation(),
    };
  }

  protected async preview(): Promise<void> {
    this.busy.set(true);
    try {
      const pdf = await this.api.invoke(previewLeaseContract, {
        leaseId: this.data.leaseId,
        body: this.request(),
      });
      openFile(new Blob([pdf], { type: 'application/pdf' }), 'lease-contract-preview.pdf');
    } catch (error) {
      this.feedback.failed(error, undefined, () => undefined);
    } finally {
      this.busy.set(false);
    }
  }

  protected async create(): Promise<void> {
    this.busy.set(true);
    try {
      const created = await this.api.invoke(createLeaseContract, {
        leaseId: this.data.leaseId,
        body: this.request(),
      });
      this.feedback.saved();
      this.dialogRef.close(created);
    } catch (error) {
      this.feedback.failed(error, undefined, () => undefined);
    } finally {
      this.busy.set(false);
    }
  }
}
