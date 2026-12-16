import { ChangeDetectionStrategy, Component, inject, input, resource, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatRadioModule } from '@angular/material/radio';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoDirective } from '@jsverse/transloco';
import { EmptyState } from '../../core/layout/empty-state';
import { startWith } from 'rxjs';

import {
  Api,
  OccupantResponse,
  addLeaseOccupant,
  createLandlordConfirmation,
  listConfirmationPersons,
  listLeaseOccupants,
  moveOutLeaseOccupant,
} from '../../api';
import { formatDate } from '../../core/format';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { notBlank, personName } from '../../core/forms/validation-messages';
import { HelpLink } from '../../help/help-link';
import { RELATIONSHIPS } from '../portal/portal-request-form';
import { today } from '../tasks/tasks';
import { SectionHeader } from '../../core/layout/section-header';

/**
 * Co-residents and permissions of a lease (requirement 061, decisions 174-178): who lives in the dwelling besides the
 * tenants, the permissions and refusals of the landlord with their letters, and the landlord confirmation (§ 19 BMG).
 */
@Component({
  selector: 'ot-occupant-section',
  imports: [
    SectionHeader,
    EmptyState,
    DATE_PICKER,
    HelpLink,
    MatButtonModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatRadioModule,
    MatSelectModule,
    ReactiveFormsModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrl: '../properties/property-detail-page.scss',
  template: `
    <section class="card" data-testid="occupant-section" *transloco="let t; currentLang as lang">
      <ot-section-header>
        <div class="ot-title">
          <h2>{{ t('occupants.title') }}</h2>
          <ot-help-link chapter="leases" anchor="occupants" />
        </div>
        <span class="spacer"></span>
        @if (canEdit()) {
          <button matButton type="button" data-testid="occupant-add" (click)="mode.set('occupant')">
            <mat-icon>person_add</mat-icon>
            {{ t('occupants.add') }}
          </button>
        }
        @if (canWriteLetters() && landlordConfirmation()) {
          <button
            matButton
            type="button"
            data-testid="confirmation-create"
            (click)="mode.set('confirmation')"
          >
            <mat-icon>verified</mat-icon>
            {{ t('occupants.confirmation') }}
          </button>
        }
      </ot-section-header>

      @if (mode() === 'occupant') {
        <form class="inline" [formGroup]="occupant" (ngSubmit)="addOccupant()">
          <mat-form-field>
            <mat-label>{{ t('portal.requestForm.firstName') }}</mat-label>
            <input matInput formControlName="firstName" data-testid="occupant-first-name" />
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('portal.requestForm.lastName') }}</mat-label>
            <input matInput formControlName="lastName" data-testid="occupant-last-name" />
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('portal.requestForm.relationship') }}</mat-label>
            <mat-select formControlName="relationship" data-testid="occupant-relationship">
              @for (r of relationships; track r) {
                <mat-option [value]="r">{{
                  t('portal.requestForm.relationships.' + r)
                }}</mat-option>
              }
            </mat-select>
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('occupants.movedInOn') }}</mat-label>
            <input matInput [matDatepicker]="pickerIn" formControlName="movedInOn" />
            <mat-datepicker-toggle matIconSuffix [for]="pickerIn" />
            <mat-datepicker #pickerIn />
          </mat-form-field>
          <button matButton type="button" (click)="mode.set(null)">{{ t('common.cancel') }}</button>
          <button matButton="filled" type="submit" [disabled]="busy()" data-testid="occupant-save">
            {{ t('common.save') }}
          </button>
        </form>
      }

      @if (mode() === 'confirmation') {
        <form class="inline" [formGroup]="confirmation" (ngSubmit)="createConfirmation()">
          <mat-radio-group formControlName="event">
            <mat-radio-button value="MOVE_IN">{{
              t('portal.requestForm.moveIn')
            }}</mat-radio-button>
            <mat-radio-button value="MOVE_OUT">{{
              t('portal.requestForm.moveOut')
            }}</mat-radio-button>
          </mat-radio-group>
          <mat-form-field>
            <mat-label>{{ t('portal.requestForm.date') }}</mat-label>
            <input matInput [matDatepicker]="pickerConfirmation" formControlName="date" />
            <mat-datepicker-toggle matIconSuffix [for]="pickerConfirmation" />
            <mat-datepicker #pickerConfirmation />
          </mat-form-field>
          <div>
            @for (p of persons.hasValue() ? persons.value() : []; track p) {
              <mat-checkbox
                [checked]="chosen().includes(p)"
                (change)="toggle(p, $event.checked)"
                [attr.data-testid]="'confirmation-person-' + $index"
                >{{ p }}</mat-checkbox
              >
            }
          </div>
          <button matButton type="button" (click)="mode.set(null)">{{ t('common.cancel') }}</button>
          <button
            matButton="filled"
            type="submit"
            [disabled]="busy() || chosen().length === 0"
            data-testid="confirmation-save"
          >
            {{ t('occupants.createConfirmation') }}
          </button>
        </form>
      }

      @if (data.hasValue()) {
        @let d = data.value();
        @if (d.occupants.length === 0) {
          <ot-empty-state icon="groups" [text]="t('occupants.empty')" />
        }
        <ul class="list">
          @for (o of d.occupants; track o.id) {
            <li [attr.data-testid]="'occupant-' + o.id">
              {{ o.firstName }} {{ o.lastName }} ({{
                t('portal.requestForm.relationships.' + o.relationship)
              }}) · {{ t('occupants.since', { date: date(o.movedInOn, lang) }) }}
              @if (o.movedOutOn) {
                · {{ t('occupants.until', { date: date(o.movedOutOn, lang) }) }}
              } @else if (canEdit()) {
                <button
                  matButton
                  type="button"
                  [attr.data-testid]="'occupant-move-out-' + o.id"
                  (click)="moveOut(o)"
                >
                  {{ t('occupants.moveOutToday') }}
                </button>
              }
            </li>
          }
        </ul>
        @if (d.permissions.length > 0) {
          <h3>{{ t('occupants.permissions') }}</h3>
          <ul class="list">
            @for (p of d.permissions; track p.id) {
              <li [attr.data-testid]="'permission-' + p.id">
                {{ t('occupants.kinds.' + p.kind) }} · {{ p.persons }} ·
                {{ date(p.validFrom, lang) }}
                @if (p.validTo) {
                  – {{ date(p.validTo, lang) }}
                }
                · <strong>{{ t('occupants.decisions.' + p.decision) }}</strong>
                @if (p.conditions) {
                  <div class="hint">{{ p.conditions }}</div>
                }
                @if (p.surchargeNote) {
                  <div class="hint" [attr.data-testid]="'permission-surcharge-' + p.id">
                    {{ t('occupants.surchargeNote', { note: p.surchargeNote }) }}
                  </div>
                }
                @if (p.reason) {
                  <div class="hint">{{ p.reason }}</div>
                }
              </li>
            }
          </ul>
        }
      }
    </section>
  `,
  styles: `
    .spacer {
      flex: 1;
    }
    .inline {
      display: flex;
      flex-wrap: wrap;
      gap: var(--ot-space-2);
      align-items: baseline;
      margin-bottom: var(--ot-space-4);
    }
    .list {
      padding-left: 1.25rem;
    }
  `,
})
export class OccupantSection {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);

  readonly leaseId = input.required<number>();
  readonly canEdit = input(false);
  /** The landlord confirmation of § 19 BMG exists for properties in Germany only (decision 204). */
  readonly landlordConfirmation = input(true);
  readonly canWriteLetters = input(false);

  protected readonly relationships = RELATIONSHIPS;
  protected readonly mode = signal<'occupant' | 'confirmation' | null>(null);
  protected readonly busy = signal(false);
  protected readonly chosen = signal<string[]>([]);

  protected readonly data = resource({
    params: () => ({ leaseId: this.leaseId() }),
    loader: ({ params }) => this.api.invoke(listLeaseOccupants, params),
  });
  protected readonly occupant = new FormGroup({
    firstName: new FormControl('', { nonNullable: true, validators: [notBlank, personName] }),
    lastName: new FormControl('', { nonNullable: true, validators: [notBlank, personName] }),
    relationship: new FormControl<string | null>(null, Validators.required),
    movedInOn: new FormControl(today(), { nonNullable: true, validators: Validators.required }),
  });
  protected readonly confirmation = new FormGroup({
    event: new FormControl<'MOVE_IN' | 'MOVE_OUT'>('MOVE_IN', { nonNullable: true }),
    date: new FormControl(today(), { nonNullable: true, validators: Validators.required }),
  });
  private readonly confirmationDate = toSignal(
    this.confirmation.controls.date.valueChanges.pipe(startWith(today())),
  );
  protected readonly persons = resource({
    params: () => {
      const date = this.confirmationDate();
      return this.mode() === 'confirmation' && date ? { leaseId: this.leaseId(), date } : undefined;
    },
    loader: ({ params }) => this.api.invoke(listConfirmationPersons, params),
  });

  protected date(value: string | null | undefined, language: string): string {
    return formatDate(value, language);
  }

  protected toggle(person: string, checked: boolean): void {
    this.chosen.update((list) => (checked ? [...list, person] : list.filter((p) => p !== person)));
  }

  protected async addOccupant(): Promise<void> {
    if (this.occupant.invalid) {
      this.occupant.markAllAsTouched();
      return;
    }
    const v = this.occupant.getRawValue();
    await this.run(async () => {
      this.data.set(
        await this.api.invoke(addLeaseOccupant, {
          leaseId: this.leaseId(),
          body: {
            firstName: v.firstName.trim(),
            lastName: v.lastName.trim(),
            relationship: v.relationship!,
            movedInOn: v.movedInOn,
          },
        }),
      );
      this.occupant.reset({ movedInOn: today() });
      this.mode.set(null);
    });
  }

  protected async moveOut(occupant: OccupantResponse): Promise<void> {
    await this.run(async () => {
      this.data.set(
        await this.api.invoke(moveOutLeaseOccupant, {
          leaseId: this.leaseId(),
          occupantId: occupant.id,
          body: { movedOutOn: today(), version: occupant.version },
        }),
      );
    });
  }

  protected async createConfirmation(): Promise<void> {
    const v = this.confirmation.getRawValue();
    await this.run(async () => {
      await this.api.invoke(createLandlordConfirmation, {
        leaseId: this.leaseId(),
        body: { event: v.event, date: v.date, persons: this.chosen() },
      });
      this.chosen.set([]);
      this.mode.set(null);
    });
  }

  private async run(action: () => Promise<void>): Promise<void> {
    this.busy.set(true);
    try {
      await action();
      this.feedback.saved();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.data.reload());
    } finally {
      this.busy.set(false);
    }
  }
}
