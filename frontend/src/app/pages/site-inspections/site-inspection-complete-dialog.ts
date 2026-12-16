import { ChangeDetectionStrategy, Component, inject, resource, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoDirective } from '@jsverse/transloco';

import { Api, listTickets } from '../../api';
import { HelpLink } from '../../help/help-link';
import { EmptyState } from '../../core/layout/empty-state';

export interface CompletionDefect {
  readonly clientId: string;
  readonly text: string;
  readonly note?: string;
  readonly place: string;
  readonly photos: number;
}

export interface SiteInspectionCompleteData {
  readonly propertyId: number;
  readonly defects: readonly CompletionDefect[];
}

export type DefectAction = 'TICKET' | 'ADD' | 'NONE';

/** What the dialog returns: the protocol details and a decision per defect (decision 496). */
export interface SiteInspectionCompletion {
  readonly participants?: string;
  readonly weather?: string;
  readonly defects: { clientId: string; action: DefectAction; ticketId?: number }[];
}

/**
 * "Complete" (requirement 179, decisions 496–497): every defect becomes a ticket (default), is added to an open
 * ticket of the property or stays without one; participants and weather go into the protocol.
 */
@Component({
  selector: 'ot-site-inspection-complete-dialog',
  imports: [
    EmptyState,
    FormsModule,
    HelpLink,
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title class="ot-title">
        {{ t('siteInspections.complete.title') }}
        <ot-help-link chapter="site-inspection" anchor="complete" />
      </h2>
      <mat-dialog-content>
        <div class="fields">
          <mat-form-field>
            <mat-label>{{ t('siteInspections.complete.participants') }}</mat-label>
            <input
              matInput
              maxlength="500"
              [(ngModel)]="participants"
              data-testid="site-inspection-participants"
            />
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('siteInspections.complete.weather') }}</mat-label>
            <input
              matInput
              maxlength="200"
              [(ngModel)]="weather"
              data-testid="site-inspection-weather"
            />
          </mat-form-field>
        </div>
        <h3>{{ t('siteInspections.complete.defects', { count: data.defects.length }) }}</h3>
        @if (data.defects.length === 0) {
          <ot-empty-state [text]="t('siteInspections.complete.noDefects')" />
        }
        <ul class="defects" data-testid="site-inspection-defects">
          @for (d of data.defects; track d.clientId; let i = $index) {
            <li>
              <strong>{{ d.text }}</strong>
              @if (d.note || d.place) {
                <div class="hint">
                  {{ d.note }}
                  @if (d.note && d.place) {
                    ·
                  }
                  {{ d.place }}
                </div>
              }
              @if (d.photos) {
                <div class="hint">
                  {{ t('siteInspections.complete.photos', { count: d.photos }) }}
                </div>
              }
              <div class="decision">
                <mat-form-field subscriptSizing="dynamic">
                  <mat-label>{{ t('siteInspections.complete.action') }}</mat-label>
                  <mat-select
                    [value]="actions()[i]"
                    (valueChange)="setAction(i, $event)"
                    [attr.data-testid]="'site-inspection-action-' + i"
                  >
                    @for (a of ACTIONS; track a) {
                      <mat-option
                        [value]="a"
                        [attr.data-testid]="'site-inspection-action-option-' + a"
                        >{{ t('siteInspections.complete.actions.' + a) }}</mat-option
                      >
                    }
                  </mat-select>
                </mat-form-field>
                @if (actions()[i] === 'ADD') {
                  <mat-form-field subscriptSizing="dynamic">
                    <mat-label>{{ t('siteInspections.complete.ticket') }}</mat-label>
                    <mat-select
                      [value]="ticketIds()[i]"
                      (valueChange)="setTicket(i, $event)"
                      [attr.data-testid]="'site-inspection-ticket-' + i"
                    >
                      @for (ticket of tickets.value() ?? []; track ticket.id) {
                        <mat-option [value]="ticket.id"
                          >{{ ticket.reference }} {{ ticket.title }}</mat-option
                        >
                      }
                    </mat-select>
                  </mat-form-field>
                }
              </div>
            </li>
          }
        </ul>
        <p class="hint">{{ t('siteInspections.complete.hint') }}</p>
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button matButton type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
        <button
          matButton="filled"
          type="button"
          [disabled]="!valid()"
          (click)="done()"
          data-testid="site-inspection-complete-confirm"
        >
          {{ t('siteInspections.complete.confirm') }}
        </button>
      </mat-dialog-actions>
    </ng-container>
  `,
  styles: `
    .fields {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(14rem, 1fr));
      gap: var(--ot-space-2);
    }
    .defects {
      list-style: none;
      padding: 0;
      margin: 0;
    }
    .defects li {
      padding: var(--ot-space-2) 0;
      border-bottom: 1px solid var(--mat-sys-outline-variant);
    }
    .decision {
      display: flex;
      flex-wrap: wrap;
      gap: var(--ot-space-2);
      margin-top: var(--ot-space-2);
    }
    .decision mat-form-field {
      flex: 1 1 12rem;
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-small);
    }
  `,
})
export class SiteInspectionCompleteDialog {
  private readonly api = inject(Api);
  private readonly ref = inject(
    MatDialogRef<SiteInspectionCompleteDialog, SiteInspectionCompletion>,
  );
  protected readonly data = inject<SiteInspectionCompleteData>(MAT_DIALOG_DATA);
  protected readonly ACTIONS: readonly DefectAction[] = ['TICKET', 'ADD', 'NONE'];

  protected participants = '';
  protected weather = '';
  protected readonly actions = signal<DefectAction[]>(this.data.defects.map(() => 'TICKET'));
  protected readonly ticketIds = signal<(number | undefined)[]>(
    this.data.defects.map(() => undefined),
  );
  protected readonly tickets = resource({
    loader: async () =>
      (
        await this.api.invoke(listTickets, {
          propertyId: this.data.propertyId,
          open: true,
          size: 100,
        })
      ).items,
  });

  protected setAction(index: number, action: DefectAction): void {
    this.actions.update((a) => a.map((v, i) => (i === index ? action : v)));
  }

  protected setTicket(index: number, ticketId: number): void {
    this.ticketIds.update((a) => a.map((v, i) => (i === index ? ticketId : v)));
  }

  protected valid(): boolean {
    return this.actions().every((a, i) => a !== 'ADD' || this.ticketIds()[i] !== undefined);
  }

  protected done(): void {
    this.ref.close({
      participants: this.participants.trim() || undefined,
      weather: this.weather.trim() || undefined,
      defects: this.data.defects.map((d, i) => ({
        clientId: d.clientId,
        action: this.actions()[i],
        ticketId: this.actions()[i] === 'ADD' ? this.ticketIds()[i] : undefined,
      })),
    });
  }
}
