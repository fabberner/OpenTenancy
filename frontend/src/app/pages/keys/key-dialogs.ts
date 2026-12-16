import {
  ChangeDetectionStrategy,
  Component,
  inject,
  resource,
  Signal,
  signal,
} from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormArray, FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatAutocompleteModule } from '@angular/material/autocomplete';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatTooltipModule } from '@angular/material/tooltip';
import { TranslocoDirective } from '@jsverse/transloco';

import { Api } from '../../api/api';
import { addKeys } from '../../api/fn/keys/add-keys';
import { createKeyType } from '../../api/fn/keys/create-key-type';
import { createLockingSystem } from '../../api/fn/keys/create-locking-system';
import { issueKeys } from '../../api/fn/keys/issue-keys';
import { recordKeyLoss } from '../../api/fn/keys/record-key-loss';
import { returnKeys } from '../../api/fn/keys/return-keys';
import { updateKeyType } from '../../api/fn/keys/update-key-type';
import { listLeases } from '../../api/fn/leases/list-leases';
import { listUsers } from '../../api/fn/users/list-users';
import type { KeyTypeResponse } from '../../api/models/key-type-response';
import type { LockingSystemResponse } from '../../api/models/locking-system-response';
import type { LossResponse } from '../../api/models/loss-response';
import type { ReceiptResponse } from '../../api/models/receipt-response';
import {
  ContactOption,
  contactName,
  contactSuggestions,
  selectedContact,
} from '../../core/contacts/contact-search';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { SignaturePad } from '../handover/signature-pad';
import { today } from '../tasks/tasks';
import { Notice } from '../../core/layout/notice';

export const KEY_KINDS = [
  'APARTMENT',
  'HOUSE_DOOR',
  'MAILBOX',
  'CELLAR',
  'GARAGE',
  'COMMON_ROOM',
  'MASTER',
  'OTHER',
] as const;
type KeyKind = (typeof KEY_KINDS)[number];

/** A new locking system of a property (requirement 176, decision 478). */
@Component({
  selector: 'ot-locking-system-dialog',
  imports: [
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
    ReactiveFormsModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>{{ t('keys.addSystem') }}</h2>
      <form [formGroup]="form" (ngSubmit)="save()">
        <mat-dialog-content class="fields">
          <mat-form-field>
            <mat-label>{{ t('keys.fields.systemName') }}</mat-label>
            <input matInput formControlName="name" data-testid="system-name" />
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('keys.fields.manufacturer') }}</mat-label>
            <input matInput formControlName="manufacturer" />
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('keys.fields.systemNumber') }}</mat-label>
            <input matInput formControlName="systemNumber" data-testid="system-number" />
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('keys.fields.securityCard') }}</mat-label>
            <input matInput formControlName="securityCardLocation" />
            <mat-hint>{{ t('keys.securityCardHint') }}</mat-hint>
          </mat-form-field>
        </mat-dialog-content>
        <mat-dialog-actions align="end">
          <button matButton type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
          <button matButton="filled" type="submit" [disabled]="saving()" data-testid="system-save">
            {{ t('common.save') }}
          </button>
        </mat-dialog-actions>
      </form>
    </ng-container>
  `,
  styles: `
    .fields {
      display: flex;
      flex-direction: column;
    }
  `,
})
export class LockingSystemDialog {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly dialogRef =
    inject<MatDialogRef<LockingSystemDialog, LockingSystemResponse | undefined>>(MatDialogRef);
  private readonly propertyId = inject<number>(MAT_DIALOG_DATA);
  protected readonly saving = signal(false);
  protected readonly form = new FormGroup({
    name: new FormControl('', {
      nonNullable: true,
      validators: [Validators.required, Validators.maxLength(100)],
    }),
    manufacturer: new FormControl('', { nonNullable: true }),
    systemNumber: new FormControl('', { nonNullable: true }),
    securityCardLocation: new FormControl('', { nonNullable: true }),
  });

  protected async save(): Promise<void> {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const v = this.form.getRawValue();
    this.saving.set(true);
    try {
      const saved = await this.api.invoke(createLockingSystem, {
        propertyId: this.propertyId,
        body: {
          name: v.name.trim(),
          ...(v.manufacturer.trim() ? { manufacturer: v.manufacturer.trim() } : {}),
          ...(v.systemNumber.trim() ? { systemNumber: v.systemNumber.trim() } : {}),
          ...(v.securityCardLocation.trim()
            ? { securityCardLocation: v.securityCardLocation.trim() }
            : {}),
        },
      });
      this.feedback.saved();
      this.dialogRef.close(saved);
    } catch (error) {
      this.feedback.failed(error, this.form, () => this.dialogRef.close());
    } finally {
      this.saving.set(false);
    }
  }
}

/** A building or unit of the property a lock can be linked to (requirement 176 line 16). */
export interface LockPlace {
  readonly id: number;
  readonly name: string;
}

export interface KeyTypeDialogData {
  readonly propertyId: number;
  readonly systems: readonly LockingSystemResponse[];
  readonly type?: KeyTypeResponse;
  /** Signals, as the places may still be loading when the dialog opens. */
  readonly buildings?: Signal<readonly LockPlace[]>;
  readonly units?: Signal<readonly LockPlace[]>;
}

/** The value of the place select of a lock: '' (none), 'b<ID>' (building) or 'u<ID>' (unit). */
export function placeValue(lock: { buildingId?: number; unitId?: number }): string {
  if (lock.unitId) {
    return 'u' + lock.unitId;
  }
  return lock.buildingId ? 'b' + lock.buildingId : '';
}

/** A lock as the API takes it, from its row (requirement 216): the name and at most one place. */
export function lockOf(
  name: string,
  place: string,
): { name: string; buildingId?: number; unitId?: number } {
  const id = Number(place.slice(1));
  if (place.startsWith('b') && id) {
    return { name, buildingId: id };
  }
  if (place.startsWith('u') && id) {
    return { name, unitId: id };
  }
  return { name };
}

type LockRow = FormGroup<{ name: FormControl<string>; place: FormControl<string> }>;

function lockRow(name = '', place = ''): LockRow {
  return new FormGroup({
    name: new FormControl(name, { nonNullable: true, validators: Validators.maxLength(100) }),
    place: new FormControl(place, { nonNullable: true }),
  });
}

/** A key type with the locks it opens and, when new, its first keys (decision 478). */
@Component({
  selector: 'ot-key-type-dialog',
  imports: [
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    MatTooltipModule,
    ReactiveFormsModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>{{ data.type ? t('keys.editType') : t('keys.addType') }}</h2>
      <form [formGroup]="form" (ngSubmit)="save()">
        <mat-dialog-content class="fields">
          <mat-form-field>
            <mat-label>{{ t('keys.fields.typeName') }}</mat-label>
            <input matInput formControlName="name" data-testid="key-type-name" />
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('keys.fields.kind') }}</mat-label>
            <mat-select formControlName="kind" data-testid="key-type-kind">
              @for (k of kinds; track k) {
                <mat-option [value]="k">{{ t('keys.kinds.' + k) }}</mat-option>
              }
            </mat-select>
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('keys.fields.system') }}</mat-label>
            <mat-select formControlName="lockingSystemId" data-testid="key-type-system">
              <mat-option [value]="null">{{ t('keys.noSystem') }}</mat-option>
              @for (s of data.systems; track s.id) {
                <mat-option [value]="s.id">{{ s.name }}</mat-option>
              }
            </mat-select>
          </mat-form-field>
          <h3>{{ t('keys.fields.locks') }}</h3>
          @for (lock of locks.controls; track lock; let i = $index) {
            <div class="lock" [formGroup]="lock" [attr.data-testid]="'key-lock-' + i">
              <mat-form-field>
                <mat-label>{{ t('keys.fields.lockName') }}</mat-label>
                <input matInput formControlName="name" [attr.data-testid]="'key-lock-name-' + i" />
              </mat-form-field>
              <mat-form-field>
                <mat-label>{{ t('keys.fields.place') }}</mat-label>
                <mat-select formControlName="place" [attr.data-testid]="'key-lock-place-' + i">
                  <mat-option value="">{{ t('keys.noPlace') }}</mat-option>
                  @for (b of data.buildings?.() ?? []; track b.id) {
                    <mat-option [value]="'b' + b.id">{{ b.name }}</mat-option>
                  }
                  @for (u of data.units?.() ?? []; track u.id) {
                    <mat-option [value]="'u' + u.id">{{ u.name }}</mat-option>
                  }
                </mat-select>
              </mat-form-field>
              <button
                matIconButton
                type="button"
                (click)="locks.removeAt(i)"
                [attr.aria-label]="t('common.delete')"
                [matTooltip]="t('common.delete')"
                [attr.data-testid]="'key-lock-remove-' + i"
              >
                <mat-icon>delete</mat-icon>
              </button>
            </div>
          }
          <button
            matButton
            type="button"
            class="add-lock"
            (click)="locks.push(lockRow())"
            data-testid="key-lock-add"
          >
            <mat-icon>add</mat-icon>{{ t('keys.addLock') }}
          </button>
          <p class="hint">{{ t('keys.locksHint') }}</p>
          @if (!data.type) {
            <mat-form-field>
              <mat-label>{{ t('keys.fields.count') }}</mat-label>
              <input
                matInput
                type="number"
                min="0"
                max="50"
                formControlName="count"
                data-testid="key-type-count"
              />
            </mat-form-field>
          }
        </mat-dialog-content>
        <mat-dialog-actions align="end">
          <button matButton type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
          <button
            matButton="filled"
            type="submit"
            [disabled]="saving()"
            data-testid="key-type-save"
          >
            {{ t('common.save') }}
          </button>
        </mat-dialog-actions>
      </form>
    </ng-container>
  `,
  styles: `
    .fields {
      display: flex;
      flex-direction: column;
    }
    h3 {
      margin: var(--ot-space-2) 0 var(--ot-space-1);
      font: var(--mat-sys-title-small);
    }
    .lock {
      display: flex;
      flex-wrap: wrap;
      align-items: baseline;
      gap: 0 var(--ot-space-2);
    }
    .lock mat-form-field {
      flex: 1 1 160px;
    }
    .add-lock {
      align-self: flex-start;
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-small);
      margin: var(--ot-space-1) 0 var(--ot-space-2);
    }
  `,
})
export class KeyTypeDialog {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly dialogRef =
    inject<MatDialogRef<KeyTypeDialog, KeyTypeResponse | undefined>>(MatDialogRef);
  protected readonly data = inject<KeyTypeDialogData>(MAT_DIALOG_DATA);
  protected readonly kinds = KEY_KINDS;
  protected readonly saving = signal(false);
  protected readonly form = new FormGroup({
    name: new FormControl(this.data.type?.name ?? '', {
      nonNullable: true,
      validators: [Validators.required, Validators.maxLength(100)],
    }),
    kind: new FormControl<KeyKind>(this.data.type?.kind ?? 'APARTMENT', { nonNullable: true }),
    lockingSystemId: new FormControl<number | null>(
      this.data.type?.lockingSystemId ?? this.data.systems[0]?.id ?? null,
    ),
    locks: new FormArray<LockRow>(
      (this.data.type?.locks ?? []).map((l) => lockRow(l.name, placeValue(l))),
    ),
    count: new FormControl<number | null>(2, [Validators.min(0), Validators.max(50)]),
  });
  protected readonly locks = this.form.controls.locks;
  protected readonly lockRow = lockRow;

  protected async save(): Promise<void> {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const v = this.form.getRawValue();
    // Existing links are kept: every row sends its place (requirement 216).
    const locks = v.locks
      .map((l) => ({ ...l, name: l.name.trim() }))
      .filter((l) => l.name)
      .map((l) => lockOf(l.name, l.place));
    const body = {
      name: v.name.trim(),
      kind: v.kind,
      ...(v.lockingSystemId !== null ? { lockingSystemId: v.lockingSystemId } : {}),
      locks,
    };
    this.saving.set(true);
    try {
      const type = this.data.type;
      const saved = type
        ? await this.api.invoke(updateKeyType, {
            id: type.id,
            body: { ...body, version: type.version },
          })
        : await this.api.invoke(createKeyType, {
            propertyId: this.data.propertyId,
            body: { ...body, count: v.count ?? 0 },
          });
      this.feedback.saved();
      this.dialogRef.close(saved);
    } catch (error) {
      this.feedback.failed(error, this.form, () => this.dialogRef.close());
    } finally {
      this.saving.set(false);
    }
  }
}

export interface AddKeysDialogData {
  readonly typeId: number;
  readonly typeName: string;
}

/** Adds 1–50 numbered keys to a key type at once (requirement 176 line 17, requirement 216). */
@Component({
  selector: 'ot-add-keys-dialog',
  imports: [
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
    ReactiveFormsModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>{{ t('keys.addKeysTitle', { type: data.typeName }) }}</h2>
      <form [formGroup]="form" (ngSubmit)="save()">
        <mat-dialog-content>
          <mat-form-field>
            <mat-label>{{ t('keys.fields.count') }}</mat-label>
            <input
              matInput
              type="number"
              min="1"
              max="50"
              formControlName="count"
              data-testid="add-keys-count"
            />
            @if (form.controls.count.invalid) {
              <mat-error>{{ t('keys.countRange') }}</mat-error>
            }
          </mat-form-field>
        </mat-dialog-content>
        <mat-dialog-actions align="end">
          <button matButton type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
          <button
            matButton="filled"
            type="submit"
            [disabled]="saving()"
            data-testid="add-keys-save"
          >
            {{ t('keys.addKeys') }}
          </button>
        </mat-dialog-actions>
      </form>
    </ng-container>
  `,
})
export class AddKeysDialog {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly dialogRef = inject<MatDialogRef<AddKeysDialog, boolean>>(MatDialogRef);
  protected readonly data = inject<AddKeysDialogData>(MAT_DIALOG_DATA);
  protected readonly saving = signal(false);
  protected readonly form = new FormGroup({
    count: new FormControl<number | null>(1, [
      Validators.required,
      Validators.min(1),
      Validators.max(50),
    ]),
  });

  protected async save(): Promise<void> {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const count = this.form.controls.count.value!;
    this.saving.set(true);
    try {
      await this.api.invoke(addKeys, { id: this.data.typeId, body: { count } });
      this.feedback.saved();
      this.dialogRef.close(true);
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.dialogRef.close(true));
    } finally {
      this.saving.set(false);
    }
  }
}

export interface KeyMoveDialogData {
  readonly propertyId: number;
  /** Issue keys in stock or take issued keys back. */
  readonly mode: 'ISSUE' | 'RETURN';
  readonly keys: readonly { readonly id: number; readonly label: string }[];
}

type HolderKind = 'LEASE' | 'CONTACT' | 'USER' | 'NAME';

/** Issue keys to a holder or take them back, with a key receipt and signature (decision 479). */
@Component({
  selector: 'ot-key-move-dialog',
  imports: [
    Notice,
    DATE_PICKER,
    MatAutocompleteModule,
    MatButtonModule,
    MatCheckboxModule,
    MatDialogModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    ReactiveFormsModule,
    SignaturePad,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>
        {{ data.mode === 'ISSUE' ? t('keys.issue') : t('keys.return') }}
      </h2>
      <form [formGroup]="form" (ngSubmit)="save()">
        <mat-dialog-content class="fields">
          <p data-testid="key-move-keys">{{ labels }}</p>
          @if (data.mode === 'ISSUE') {
            <mat-form-field>
              <mat-label>{{ t('keys.fields.holderKind') }}</mat-label>
              <mat-select formControlName="holderKind" data-testid="key-holder-kind">
                @for (h of holderKinds; track h) {
                  <mat-option [value]="h">{{ t('keys.holderKinds.' + h) }}</mat-option>
                }
              </mat-select>
            </mat-form-field>
            @switch (holderKind()) {
              @case ('LEASE') {
                <mat-form-field>
                  <mat-label>{{ t('keys.holderKinds.LEASE') }}</mat-label>
                  <mat-select formControlName="leaseId" data-testid="key-holder-lease">
                    @for (l of leases.value() ?? []; track l.id) {
                      <mat-option [value]="l.id"
                        >{{ l.reference ?? '#' + l.id }} ·
                        {{ l.tenantNames.join(', ') }}</mat-option
                      >
                    }
                  </mat-select>
                </mat-form-field>
              }
              @case ('CONTACT') {
                <mat-form-field>
                  <mat-label>{{ t('keys.holderKinds.CONTACT') }}</mat-label>
                  <input
                    matInput
                    formControlName="contact"
                    [matAutocomplete]="contacts"
                    data-testid="key-holder-contact"
                  />
                  <mat-autocomplete #contacts="matAutocomplete" [displayWith]="contactName">
                    @for (c of contactOptions(); track c.id) {
                      <mat-option [value]="c">{{ c.displayName }}</mat-option>
                    }
                  </mat-autocomplete>
                </mat-form-field>
              }
              @case ('USER') {
                <mat-form-field>
                  <mat-label>{{ t('keys.holderKinds.USER') }}</mat-label>
                  <mat-select formControlName="userId" data-testid="key-holder-user">
                    @for (u of users.value() ?? []; track u.id) {
                      <mat-option [value]="u.id">{{ u.displayName ?? '#' + u.id }}</mat-option>
                    }
                  </mat-select>
                </mat-form-field>
              }
              @case ('NAME') {
                <mat-form-field>
                  <mat-label>{{ t('keys.holderKinds.NAME') }}</mat-label>
                  <input matInput formControlName="holderName" data-testid="key-holder-name" />
                </mat-form-field>
              }
            }
          }
          <mat-form-field>
            <mat-label>{{ t('keys.fields.date') }}</mat-label>
            <input
              matInput
              [matDatepicker]="pickerDate"
              formControlName="date"
              data-testid="key-move-date"
            />
            <mat-datepicker-toggle matIconSuffix [for]="pickerDate" />
            <mat-datepicker #pickerDate />
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('keys.fields.note') }}</mat-label>
            <input matInput formControlName="note" />
          </mat-form-field>
          <mat-checkbox formControlName="receipt" data-testid="key-move-receipt">
            {{ t('keys.writeReceipt') }}
          </mat-checkbox>
          @if (receipt()) {
            <p class="hint">{{ t('keys.signatureHint') }}</p>
            <ot-signature-pad (signed)="signature = $event" />
          }
          @if (message(); as m) {
            <ot-notice tone="error" role="alert">{{ t(m) }}</ot-notice>
          }
        </mat-dialog-content>
        <mat-dialog-actions align="end">
          <button matButton type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
          <button
            matButton="filled"
            type="submit"
            [disabled]="saving()"
            data-testid="key-move-save"
          >
            {{ data.mode === 'ISSUE' ? t('keys.issue') : t('keys.return') }}
          </button>
        </mat-dialog-actions>
      </form>
    </ng-container>
  `,
  styles: `
    .fields {
      display: flex;
      flex-direction: column;
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
      margin: 0;
    }
  `,
})
export class KeyMoveDialog {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly dialogRef =
    inject<MatDialogRef<KeyMoveDialog, ReceiptResponse | undefined>>(MatDialogRef);
  protected readonly data = inject<KeyMoveDialogData>(MAT_DIALOG_DATA);
  protected readonly holderKinds: readonly HolderKind[] = ['LEASE', 'CONTACT', 'USER', 'NAME'];
  protected readonly saving = signal(false);
  protected readonly message = signal<string | null>(null);
  protected readonly contactName = contactName;
  protected readonly labels = this.data.keys.map((k) => k.label).join(', ');
  protected signature: string | undefined;

  protected readonly form = new FormGroup({
    holderKind: new FormControl<HolderKind>('LEASE', { nonNullable: true }),
    leaseId: new FormControl<number | null>(null),
    contact: new FormControl<ContactOption | string | null>(null, selectedContact),
    userId: new FormControl<number | null>(null),
    holderName: new FormControl('', { nonNullable: true, validators: Validators.maxLength(200) }),
    date: new FormControl(today(), { nonNullable: true, validators: Validators.required }),
    note: new FormControl('', { nonNullable: true }),
    receipt: new FormControl(true, { nonNullable: true }),
  });
  protected readonly holderKind = toSignal(this.form.controls.holderKind.valueChanges, {
    initialValue: this.form.controls.holderKind.value,
  });
  protected readonly receipt = toSignal(this.form.controls.receipt.valueChanges, {
    initialValue: this.form.controls.receipt.value,
  });
  protected readonly contactOptions = contactSuggestions(
    toSignal(this.form.controls.contact.valueChanges, {
      initialValue: this.form.controls.contact.value,
    }),
  );
  protected readonly leases = resource({
    loader: async () =>
      (
        await this.api.invoke(listLeases, {
          propertyId: [this.data.propertyId],
          size: 100,
        })
      ).items,
  });
  protected readonly users = resource({
    loader: async () => (await this.api.invoke(listUsers)).filter((u) => u.active),
  });

  protected async save(): Promise<void> {
    const v = this.form.getRawValue();
    const date = v.date || today();
    const signature = v.receipt && this.signature ? this.signature.split(',')[1] : undefined;
    const keyIds = this.data.keys.map((k) => k.id);
    this.saving.set(true);
    this.message.set(null);
    try {
      let result: ReceiptResponse;
      if (this.data.mode === 'ISSUE') {
        const contact = v.contact && typeof v.contact === 'object' ? v.contact.id : null;
        const holder =
          v.holderKind === 'LEASE' && v.leaseId
            ? { leaseId: v.leaseId }
            : v.holderKind === 'CONTACT' && contact
              ? { contactId: contact }
              : v.holderKind === 'USER' && v.userId
                ? { userId: v.userId }
                : v.holderKind === 'NAME' && v.holderName.trim()
                  ? { holderName: v.holderName.trim() }
                  : null;
        if (!holder) {
          this.message.set('keys.holderRequired');
          return;
        }
        result = await this.api.invoke(issueKeys, {
          body: {
            keyIds,
            ...holder,
            date,
            ...(v.note.trim() ? { note: v.note.trim() } : {}),
            receipt: v.receipt,
            ...(signature ? { signature } : {}),
          },
        });
      } else {
        result = await this.api.invoke(returnKeys, {
          body: {
            keyIds,
            date,
            ...(v.note.trim() ? { note: v.note.trim() } : {}),
            receipt: v.receipt,
            ...(signature ? { signature } : {}),
          },
        });
      }
      this.feedback.saved();
      this.dialogRef.close(result);
    } catch (error) {
      this.feedback.failed(error, this.form, () => this.dialogRef.close());
    } finally {
      this.saving.set(false);
    }
  }
}

/** Records a lost key and shows the locks it opens (decision 480). */
@Component({
  selector: 'ot-key-loss-dialog',
  imports: [
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
    ReactiveFormsModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>{{ t('keys.loss') }}: {{ data.label }}</h2>
      <mat-dialog-content class="fields">
        @if (result(); as r) {
          <p>{{ t('keys.affectedLocks') }}</p>
          <ul data-testid="key-affected-locks">
            @for (lock of r.affectedLocks; track lock) {
              <li>{{ lock }}</li>
            } @empty {
              <li>{{ t('keys.noLocks') }}</li>
            }
          </ul>
          <p class="hint">{{ t('keys.lossHint') }}</p>
        } @else {
          <mat-form-field>
            <mat-label>{{ t('keys.fields.note') }}</mat-label>
            <textarea matInput rows="2" [formControl]="note" data-testid="key-loss-note"></textarea>
            <mat-hint>{{ t('keys.costHint') }}</mat-hint>
          </mat-form-field>
        }
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        @if (result(); as r) {
          <button matButton type="button" [mat-dialog-close]="r">{{ t('common.close') }}</button>
          <button
            matButton="filled"
            type="button"
            [mat-dialog-close]="{ loss: r, ticket: true }"
            data-testid="key-loss-ticket"
          >
            {{ t('keys.replaceCylinder') }}
          </button>
        } @else {
          <button matButton type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
          <button
            matButton="filled"
            type="button"
            (click)="save()"
            [disabled]="saving()"
            data-testid="key-loss-save"
          >
            {{ t('keys.loss') }}
          </button>
        }
      </mat-dialog-actions>
    </ng-container>
  `,
  styles: `
    .fields {
      display: flex;
      flex-direction: column;
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
    }
  `,
})
export class KeyLossDialog {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly dialogRef = inject<MatDialogRef<KeyLossDialog>>(MatDialogRef);
  protected readonly data = inject<{ readonly id: number; readonly label: string }>(
    MAT_DIALOG_DATA,
  );
  protected readonly saving = signal(false);
  protected readonly result = signal<LossResponse | null>(null);
  protected readonly note = new FormControl('', { nonNullable: true });

  protected async save(): Promise<void> {
    this.saving.set(true);
    try {
      this.result.set(
        await this.api.invoke(recordKeyLoss, {
          id: this.data.id,
          body: { ...(this.note.value.trim() ? { note: this.note.value.trim() } : {}) },
        }),
      );
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.dialogRef.close());
    } finally {
      this.saving.set(false);
    }
  }
}
