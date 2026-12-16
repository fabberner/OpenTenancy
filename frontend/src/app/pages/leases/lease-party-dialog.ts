import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatAutocompleteModule } from '@angular/material/autocomplete';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoDirective } from '@jsverse/transloco';

import { Api, LeaseResponse, PartyResponse, addLeaseParty, updateLeaseParty } from '../../api';
import {
  ContactOption,
  contactName,
  contactSuggestions,
  selectedContact,
} from '../../core/contacts/contact-search';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { validPeriod, validationMessage } from '../../core/forms/validation-messages';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';

export interface LeasePartyData {
  readonly leaseId: number;
  readonly party?: PartyResponse;
}

type Role = PartyResponse['role'];

/** Add or change a tenant or guarantor of a lease (requirement 006). */
@Component({
  selector: 'ot-lease-party-dialog',
  imports: [
    DATE_PICKER,
    ReactiveFormsModule,
    MatAutocompleteModule,
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrl: './lease-dialogs.scss',
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>
        {{ t(data.party ? 'leases.party.editTitle' : 'leases.party.createTitle') }}
      </h2>
      <form [formGroup]="form" (ngSubmit)="save()">
        <mat-dialog-content class="content">
          <mat-form-field>
            <mat-label>{{ t('leases.fields.contact') }}</mat-label>
            <input
              matInput
              formControlName="contact"
              data-testid="party-contact"
              [matAutocomplete]="partySuggestions"
            />
            <mat-autocomplete #partySuggestions="matAutocomplete" [displayWith]="contactName">
              @for (c of suggestions(); track c.id) {
                <mat-option [value]="c" [attr.data-testid]="'party-contact-option-' + c.id">
                  {{ c.displayName }}
                </mat-option>
              }
            </mat-autocomplete>
            @if (message('contact'); as m) {
              <mat-error>{{ t(m.key, m.params) }}</mat-error>
            }
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('leases.fields.role') }}</mat-label>
            <mat-select formControlName="role" data-testid="party-role">
              @for (r of roles; track r) {
                <mat-option [value]="r" [attr.data-testid]="'party-role-' + r">
                  {{ t('leases.roles.' + r) }}
                </mat-option>
              }
            </mat-select>
          </mat-form-field>
          <div class="row">
            <mat-form-field>
              <mat-label>{{ t('leases.fields.partyFrom') }}</mat-label>
              <input [matDatepicker]="pickerValidfrom" matInput formControlName="validFrom" />
              <mat-datepicker-toggle matIconSuffix [for]="pickerValidfrom" />
              <mat-datepicker #pickerValidfrom />
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('leases.fields.partyTo') }}</mat-label>
              <input
                [matDatepicker]="pickerValidto"
                matInput
                formControlName="validTo"
                data-testid="party-valid-to"
              />
              <mat-datepicker-toggle matIconSuffix [for]="pickerValidto" />
              <mat-datepicker #pickerValidto />
              @if (message('validTo'); as m) {
                <mat-error>{{ t(m.key, m.params) }}</mat-error>
              }
            </mat-form-field>
          </div>
        </mat-dialog-content>
        <mat-dialog-actions align="end">
          <button matButton type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
          <button matButton="filled" type="submit" data-testid="party-save" [disabled]="saving()">
            {{ t('common.save') }}
          </button>
        </mat-dialog-actions>
      </form>
    </ng-container>
  `,
})
export class LeasePartyDialog {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly dialogRef =
    inject<MatDialogRef<LeasePartyDialog, LeaseResponse | 'reload'>>(MatDialogRef);
  protected readonly data = inject<LeasePartyData>(MAT_DIALOG_DATA);

  protected readonly roles: readonly Role[] = ['TENANT', 'GUARANTOR'];
  protected readonly saving = signal(false);
  protected readonly form = new FormGroup(
    {
      contact: new FormControl<ContactOption | string | null>(
        this.data.party
          ? { id: this.data.party.contactId, displayName: this.data.party.contactName }
          : null,
        [Validators.required, selectedContact],
      ),
      role: new FormControl<Role>(this.data.party?.role ?? 'TENANT', { nonNullable: true }),
      validFrom: new FormControl(this.data.party?.validFrom ?? '', { nonNullable: true }),
      validTo: new FormControl(this.data.party?.validTo ?? '', { nonNullable: true }),
    },
    { validators: validPeriod },
  );
  private readonly input = toSignal(this.form.controls.contact.valueChanges, {
    initialValue: this.form.controls.contact.value,
  });
  protected readonly suggestions = contactSuggestions(this.input);
  protected readonly contactName = contactName;

  protected message(field: 'contact' | 'validTo') {
    return validationMessage(this.form.controls[field].errors);
  }

  protected async save(): Promise<void> {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const v = this.form.getRawValue();
    const body = {
      contactId: (v.contact as ContactOption).id,
      role: v.role,
      ...(v.validFrom ? { validFrom: v.validFrom } : {}),
      ...(v.validTo ? { validTo: v.validTo } : {}),
    };
    this.saving.set(true);
    try {
      const { leaseId, party } = this.data;
      const saved = party
        ? await this.api.invoke(updateLeaseParty, {
            id: leaseId,
            partyId: party.id,
            body: { ...body, version: party.version },
          })
        : await this.api.invoke(addLeaseParty, { id: leaseId, body });
      this.feedback.saved();
      this.dialogRef.close(saved);
    } catch (error) {
      this.feedback.failed(error, this.form, () => this.dialogRef.close('reload'));
    } finally {
      this.saving.set(false);
    }
  }
}
