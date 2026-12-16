import { ChangeDetectionStrategy, Component, inject, input, resource, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoDirective } from '@jsverse/transloco';

import {
  Api,
  BoardMemberResponse,
  addAdvisoryBoardMember,
  endAdvisoryBoardMember,
  listAdvisoryBoard,
  listCommunityOwners,
} from '../../api';
import { formatPeriod } from '../../core/format';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';

/** The advisory board of a community (requirement 031, decision 114): owners with chair and term. */
@Component({
  selector: 'ot-board-tab',
  imports: [
    DATE_PICKER,
    ReactiveFormsModule,
    MatButtonModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t; currentLang as lang">
      <table class="table" data-testid="advisory-board">
        <tbody>
          @for (m of members.value() ?? []; track m.id) {
            <tr>
              <td>
                {{ m.name }}
                @if (m.chair) {
                  · {{ t('board.chair') }}
                }
              </td>
              <td>{{ formatPeriod(m.validFrom, m.validTo, lang) }}</td>
              <td>
                @if (canEdit() && !m.validTo) {
                  <button matButton type="button" (click)="end(m)" [disabled]="busy()">
                    {{ t('board.end') }}
                  </button>
                }
              </td>
            </tr>
          } @empty {
            <tr>
              <td colspan="3">{{ t('board.none') }}</td>
            </tr>
          }
        </tbody>
      </table>
      @if (canEdit()) {
        <form class="inline" [formGroup]="form" (submit)="$event.preventDefault(); add()">
          <mat-form-field>
            <mat-label>{{ t('board.member') }}</mat-label>
            <mat-select formControlName="contactId">
              @for (o of owners(); track o.id) {
                <mat-option [value]="o.id">{{ o.name }}</mat-option>
              }
            </mat-select>
            <mat-hint>{{ t('board.hint') }}</mat-hint>
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('board.from') }}</mat-label>
            <input [matDatepicker]="pickerValidfrom" matInput formControlName="validFrom" />
            <mat-datepicker-toggle matIconSuffix [for]="pickerValidfrom" />
            <mat-datepicker #pickerValidfrom />
          </mat-form-field>
          <mat-checkbox formControlName="chair">{{ t('board.chair') }}</mat-checkbox>
          <button matButton="tonal" type="submit" [disabled]="busy()">{{ t('board.add') }}</button>
        </form>
      }
    </ng-container>
  `,
  styles: `
    .inline {
      display: flex;
      flex-wrap: wrap;
      gap: var(--ot-space-2);
      align-items: baseline;
      margin-top: var(--ot-space-4);
    }
    .table {
      width: 100%;
      border-collapse: collapse;
    }
    .table td {
      padding: 6px var(--ot-space-2);
      border-bottom: 1px solid var(--mat-sys-outline-variant);
    }
  `,
})
export class BoardTab {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);

  readonly communityId = input.required<number>();
  readonly canEdit = input.required<boolean>();

  protected readonly formatPeriod = formatPeriod;
  protected readonly busy = signal(false);
  protected readonly members = resource({
    params: () => ({ id: this.communityId() }),
    loader: ({ params }) => this.api.invoke(listAdvisoryBoard, params),
  });
  /** The owners of the community, the candidates for the board. */
  protected readonly ownerList = resource({
    params: () => (this.canEdit() ? { id: this.communityId() } : undefined),
    loader: ({ params }) => this.api.invoke(listCommunityOwners, params),
  });
  protected readonly form = new FormGroup({
    contactId: new FormControl<number | null>(null, Validators.required),
    validFrom: new FormControl(new Date().toISOString().slice(0, 10), {
      nonNullable: true,
      validators: Validators.required,
    }),
    chair: new FormControl(false, { nonNullable: true }),
  });

  protected owners(): { id: number; name: string }[] {
    return (this.ownerList.value() ?? []).map((o) => ({ id: o.contactId, name: o.name }));
  }

  protected async add(): Promise<void> {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const v = this.form.getRawValue();
    await this.run(async () => {
      this.members.set(
        await this.api.invoke(addAdvisoryBoardMember, {
          id: this.communityId(),
          body: { contactId: v.contactId!, validFrom: v.validFrom, chair: v.chair },
        }),
      );
      this.form.controls.contactId.reset();
    });
  }

  protected async end(member: BoardMemberResponse): Promise<void> {
    await this.run(async () => {
      this.members.set(
        await this.api.invoke(endAdvisoryBoardMember, {
          id: this.communityId(),
          memberId: member.id,
          body: { validTo: new Date().toISOString().slice(0, 10), version: member.version },
        }),
      );
    });
  }

  private async run(action: () => Promise<void>): Promise<void> {
    this.busy.set(true);
    try {
      await action();
      this.feedback.saved();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.members.reload());
    } finally {
      this.busy.set(false);
    }
  }
}
