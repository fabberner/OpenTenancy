import { ChangeDetectionStrategy, Component, inject, input, resource, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoDirective } from '@jsverse/transloco';

import { Api, createMeeting, listMeetings } from '../../api';
import { formatDateTime } from '../../core/format';
import { SaveFeedback } from '../../core/forms/save-feedback.service';

/** The owners' meetings of a community and planning a new one (requirement 031). */
@Component({
  selector: 'ot-meetings-tab',
  imports: [
    ReactiveFormsModule,
    RouterLink,
    MatButtonModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t; currentLang as lang">
      @if (canEdit()) {
        <form class="inline" [formGroup]="form" (submit)="$event.preventDefault(); create()">
          <mat-form-field>
            <mat-label>{{ t('meetings.kind') }}</mat-label>
            <mat-select formControlName="kind">
              <mat-option value="ORDINARY">{{ t('meetings.kinds.ORDINARY') }}</mat-option>
              <mat-option value="EXTRAORDINARY">{{ t('meetings.kinds.EXTRAORDINARY') }}</mat-option>
            </mat-select>
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('meetings.startsAt') }}</mat-label>
            <input
              matInput
              type="datetime-local"
              formControlName="startsAt"
              data-testid="meeting-starts"
            />
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('meetings.place') }}</mat-label>
            <input matInput formControlName="place" data-testid="meeting-place" />
          </mat-form-field>
          <button matButton="tonal" type="submit" [disabled]="busy()" data-testid="meeting-create">
            {{ t('meetings.plan') }}
          </button>
        </form>
      }
      <table class="table" data-testid="meetings">
        <thead>
          <tr>
            <th>{{ t('meetings.startsAt') }}</th>
            <th>{{ t('meetings.kind') }}</th>
            <th>{{ t('condominium.status') }}</th>
          </tr>
        </thead>
        <tbody>
          @for (m of meetings.value() ?? []; track m.id) {
            <tr>
              <td>
                <a [routerLink]="['/meetings', m.id]" [attr.data-testid]="'meeting-' + m.id">
                  {{ formatDateTime(m.startsAt, lang) }}
                </a>
              </td>
              <td>{{ t('meetings.kinds.' + m.kind) }}</td>
              <td>{{ t('meetings.statuses.' + m.status) }}</td>
            </tr>
          } @empty {
            <tr>
              <td colspan="3">{{ t('meetings.none') }}</td>
            </tr>
          }
        </tbody>
      </table>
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
    .table th,
    .table td {
      text-align: left;
      padding: 6px var(--ot-space-2);
      border-bottom: 1px solid var(--mat-sys-outline-variant);
    }
  `,
})
export class MeetingsTab {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly router = inject(Router);

  readonly communityId = input.required<number>();
  readonly canEdit = input.required<boolean>();

  protected readonly formatDateTime = formatDateTime;
  protected readonly busy = signal(false);
  protected readonly meetings = resource({
    params: () => ({ id: this.communityId() }),
    loader: ({ params }) => this.api.invoke(listMeetings, params),
  });
  protected readonly form = new FormGroup({
    kind: new FormControl<'ORDINARY' | 'EXTRAORDINARY'>('ORDINARY', { nonNullable: true }),
    startsAt: new FormControl('', { nonNullable: true, validators: Validators.required }),
    place: new FormControl('', { nonNullable: true, validators: Validators.required }),
  });

  protected async create(): Promise<void> {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const v = this.form.getRawValue();
    this.busy.set(true);
    try {
      const created = await this.api.invoke(createMeeting, {
        id: this.communityId(),
        body: {
          kind: v.kind,
          startsAt: new Date(v.startsAt).toISOString(),
          place: v.place.trim(),
          online: false,
        },
      });
      this.feedback.saved();
      await this.router.navigate(['/meetings', created.meeting.id]);
    } catch (error) {
      this.feedback.failed(error, this.form, () => this.meetings.reload());
    } finally {
      this.busy.set(false);
    }
  }
}
