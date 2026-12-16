import { ChangeDetectionStrategy, Component, inject, input, resource, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoDirective } from '@jsverse/transloco';

import {
  AnnotationRequest,
  Api,
  ResolutionResponse,
  WrittenResolutionResponse,
  addCourtDecision,
  annotateResolution,
  applyResolution,
  closeWrittenResolution,
  createWrittenResolution,
  downloadResolutionRegister,
  getWrittenResolution,
  listResolutions,
  listWrittenResolutions,
  recordConsent,
  sendWrittenResolution,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { saveFile } from '../../core/files/save-file';
import { formatDate } from '../../core/format';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';

/**
 * The resolution register of a community with search, annotations, applying accepted resolutions, court decisions
 * and written resolutions with the owners' consents (requirement 031).
 */
@Component({
  selector: 'ot-resolutions-tab',
  imports: [
    DATE_PICKER,
    ReactiveFormsModule,
    MatButtonModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t; currentLang as lang">
      <div class="inline">
        <!-- The search field of the lists (requirement 121). -->
        <label class="search ot-search">
          <mat-icon aria-hidden="true">search</mat-icon>
          <input
            type="search"
            [placeholder]="t('resolutions.search')"
            [attr.aria-label]="t('resolutions.search')"
            (input)="search.set($any($event.target).value)"
            data-testid="resolution-search"
          />
        </label>
        <button
          matButton="tonal"
          type="button"
          (click)="downloadRegister()"
          data-testid="register-pdf"
        >
          <mat-icon>picture_as_pdf</mat-icon>{{ t('resolutions.pdf') }}
        </button>
      </div>
      <table class="table" data-testid="resolutions">
        <thead>
          <tr>
            <th>{{ t('resolutions.number') }}</th>
            <th>{{ t('resolutions.date') }}</th>
            <th>{{ t('resolutions.subject') }}</th>
            <th>{{ t('resolutions.result') }}</th>
            <th></th>
          </tr>
        </thead>
        <tbody>
          @for (r of register.value() ?? []; track r.id) {
            <tr [attr.data-testid]="'resolution-' + r.number">
              <td>{{ r.number }}</td>
              <td>{{ formatDate(r.resolvedOn, lang) }} · {{ t('resolutions.kinds.' + r.kind) }}</td>
              <td>
                <strong>{{ r.title }}</strong>
                <div>{{ r.wording }}</div>
                @for (a of r.annotations; track a.id) {
                  <div class="hint">
                    {{ formatDate(a.date, lang) }} {{ t('resolutions.annotations.' + a.kind) }}:
                    {{ a.text }}
                  </div>
                }
              </td>
              <td>
                {{ t('meetings.results.' + r.result) }}
                @if (r.voteSummary) {
                  <div class="hint">{{ r.voteSummary }}</div>
                }
                @if (r.appliedAt) {
                  <div class="hint">{{ t('resolutions.applied') }}</div>
                }
              </td>
              <td>
                @if (r.applicable && currentUser.canApproveAccounting() && canEdit()) {
                  <button
                    matButton="tonal"
                    type="button"
                    (click)="apply(r)"
                    [disabled]="busy()"
                    [attr.data-testid]="'apply-' + r.number"
                  >
                    {{ t('resolutions.apply') }}
                  </button>
                }
                @if (canEdit()) {
                  <button matButton type="button" (click)="annotating.set(r.id)">
                    {{ t('resolutions.annotate') }}
                  </button>
                }
              </td>
            </tr>
            @if (annotating() === r.id) {
              <tr>
                <td colspan="5">
                  <form
                    class="inline"
                    [formGroup]="annotationForm"
                    (submit)="$event.preventDefault(); annotate(r)"
                  >
                    <mat-form-field>
                      <mat-label>{{ t('resolutions.date') }}</mat-label>
                      <input [matDatepicker]="pickerDate" matInput formControlName="date" />
                      <mat-datepicker-toggle matIconSuffix [for]="pickerDate" />
                      <mat-datepicker #pickerDate />
                    </mat-form-field>
                    <mat-form-field>
                      <mat-label>{{ t('resolutions.annotationKind') }}</mat-label>
                      <mat-select formControlName="kind">
                        @for (k of annotationKinds; track k) {
                          <mat-option [value]="k">{{
                            t('resolutions.annotations.' + k)
                          }}</mat-option>
                        }
                      </mat-select>
                    </mat-form-field>
                    <mat-form-field class="wide">
                      <mat-label>{{ t('resolutions.text') }}</mat-label>
                      <input matInput formControlName="text" />
                    </mat-form-field>
                    <button matButton="tonal" type="submit" [disabled]="busy()">
                      {{ t('common.save') }}
                    </button>
                  </form>
                </td>
              </tr>
            }
          } @empty {
            <tr>
              <td colspan="5">{{ t('resolutions.none') }}</td>
            </tr>
          }
        </tbody>
      </table>

      @if (canEdit()) {
        <h3>{{ t('resolutions.court') }}</h3>
        <form class="inline" [formGroup]="courtForm" (submit)="$event.preventDefault(); addCourt()">
          <mat-form-field>
            <mat-label>{{ t('resolutions.date') }}</mat-label>
            <input [matDatepicker]="pickerDecidedon" matInput formControlName="decidedOn" />
            <mat-datepicker-toggle matIconSuffix [for]="pickerDecidedon" />
            <mat-datepicker #pickerDecidedon />
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('resolutions.subject') }}</mat-label>
            <input matInput formControlName="title" />
          </mat-form-field>
          <mat-form-field class="wide">
            <mat-label>{{ t('resolutions.wording') }}</mat-label>
            <input matInput formControlName="wording" />
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('resolutions.result') }}</mat-label>
            <mat-select formControlName="result">
              <mat-option value="ACCEPTED">{{ t('meetings.results.ACCEPTED') }}</mat-option>
              <mat-option value="REJECTED">{{ t('meetings.results.REJECTED') }}</mat-option>
            </mat-select>
          </mat-form-field>
          <button matButton="tonal" type="submit" [disabled]="busy()">
            {{ t('resolutions.addCourt') }}
          </button>
        </form>
      }

      <h3>{{ t('resolutions.written.title') }}</h3>
      @if (canEdit()) {
        <form
          class="inline"
          [formGroup]="writtenForm"
          (submit)="$event.preventDefault(); createWritten()"
        >
          <mat-form-field>
            <mat-label>{{ t('resolutions.subject') }}</mat-label>
            <input matInput formControlName="title" data-testid="written-title" />
          </mat-form-field>
          <mat-form-field class="wide">
            <mat-label>{{ t('meetings.proposal') }}</mat-label>
            <input matInput formControlName="proposal" data-testid="written-proposal" />
          </mat-form-field>
          <mat-checkbox formControlName="majorityAllowed">{{
            t('resolutions.written.majorityAllowed')
          }}</mat-checkbox>
          <button matButton="tonal" type="submit" [disabled]="busy()" data-testid="written-create">
            {{ t('resolutions.written.create') }}
          </button>
        </form>
      }
      @for (w of written.value() ?? []; track w.id) {
        <div class="written" [attr.data-testid]="'written-' + w.id">
          <strong>{{ w.title }}</strong> ·
          {{ w.open ? t('resolutions.written.open') : t('resolutions.written.closed') }}
          <button matButton type="button" (click)="openWritten(w)">
            {{ t('resolutions.written.details') }}
          </button>
          @if (selected(); as s) {
            @if (s.id === w.id) {
              <p>{{ s.proposal }}</p>
              <table class="table">
                <tbody>
                  @for (o of s.owners ?? []; track o.contactId) {
                    <tr>
                      <td>{{ o.name }}</td>
                      <td>{{ consentText(s, o.contactId, t) }}</td>
                      <td>
                        @if (s.open && canEdit()) {
                          <button
                            matButton
                            type="button"
                            (click)="consent(s, o.contactId, true)"
                            [attr.data-testid]="'consent-yes-' + o.contactId"
                          >
                            {{ t('resolutions.written.consent') }}
                          </button>
                          <button matButton type="button" (click)="consent(s, o.contactId, false)">
                            {{ t('resolutions.written.refuse') }}
                          </button>
                        }
                      </td>
                    </tr>
                  }
                </tbody>
              </table>
              @if (s.open && canEdit()) {
                <div class="inline">
                  <button matButton="tonal" type="button" (click)="send(s)" [disabled]="busy()">
                    {{ t('resolutions.written.send') }}
                  </button>
                  <button
                    matButton="filled"
                    type="button"
                    (click)="closeWritten(s)"
                    [disabled]="busy()"
                    data-testid="written-close"
                  >
                    {{ t('resolutions.written.closeAction') }}
                  </button>
                </div>
                @if (byPost().length > 0) {
                  <p class="hint">{{ t('meetings.byPost', { names: byPost().join('; ') }) }}</p>
                }
              }
              @if (s.resolution) {
                <p data-testid="written-result">
                  {{ t('meetings.registered', { number: s.resolution.number }) }} ·
                  {{ t('meetings.results.' + s.resolution.result) }}
                </p>
              }
            }
          }
        </div>
      }
    </ng-container>
  `,
  styles: `
    .inline {
      display: flex;
      flex-wrap: wrap;
      gap: var(--ot-space-2);
      align-items: center;
      margin: var(--ot-space-2) 0;
    }
    .search {
      flex: 1 1 16rem;
    }
    .wide {
      min-width: 280px;
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
    }
    .table {
      width: 100%;
      border-collapse: collapse;
    }
    .table th,
    .table td {
      text-align: left;
      vertical-align: top;
      padding: 6px var(--ot-space-2);
      border-bottom: 1px solid var(--mat-sys-outline-variant);
    }
    .written {
      margin: var(--ot-space-2) 0;
    }
  `,
})
export class ResolutionsTab {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  protected readonly currentUser = inject(CurrentUserService);

  readonly communityId = input.required<number>();
  readonly canEdit = input.required<boolean>();

  protected readonly formatDate = formatDate;
  protected readonly annotationKinds: AnnotationRequest['kind'][] = [
    'CHALLENGED',
    'ANNULLED',
    'REVOKED',
    'NOTE',
  ];
  protected readonly busy = signal(false);
  protected readonly search = signal('');
  protected readonly annotating = signal<number | null>(null);
  protected readonly selected = signal<WrittenResolutionResponse | null>(null);
  protected readonly byPost = signal<string[]>([]);
  protected readonly register = resource({
    params: () => ({ id: this.communityId(), search: this.search() || undefined }),
    loader: ({ params }) => this.api.invoke(listResolutions, params),
  });
  protected readonly written = resource({
    params: () => ({ id: this.communityId() }),
    loader: ({ params }) => this.api.invoke(listWrittenResolutions, params),
  });
  private readonly today = new Date().toISOString().slice(0, 10);
  protected readonly annotationForm = new FormGroup({
    date: new FormControl(this.today, { nonNullable: true, validators: Validators.required }),
    kind: new FormControl<AnnotationRequest['kind']>('NOTE', { nonNullable: true }),
    text: new FormControl('', { nonNullable: true, validators: Validators.required }),
  });
  protected readonly courtForm = new FormGroup({
    decidedOn: new FormControl(this.today, { nonNullable: true, validators: Validators.required }),
    title: new FormControl('', { nonNullable: true, validators: Validators.required }),
    wording: new FormControl('', { nonNullable: true, validators: Validators.required }),
    result: new FormControl<'ACCEPTED' | 'REJECTED'>('ACCEPTED', { nonNullable: true }),
  });
  protected readonly writtenForm = new FormGroup({
    title: new FormControl('', { nonNullable: true, validators: Validators.required }),
    proposal: new FormControl('', { nonNullable: true, validators: Validators.required }),
    majorityAllowed: new FormControl(false, { nonNullable: true }),
  });

  protected consentText(
    w: WrittenResolutionResponse,
    contactId: number,
    t: (key: string) => string,
  ): string {
    const c = w.consents?.find((x) => x.contactId === contactId);
    if (!c) {
      return t('resolutions.written.pending');
    }
    return t(c.consent ? 'resolutions.written.consented' : 'resolutions.written.refused');
  }

  protected async apply(r: ResolutionResponse): Promise<void> {
    await this.run(async () => {
      await this.api.invoke(applyResolution, { id: r.id, body: {} });
      this.register.reload();
    });
  }

  protected async annotate(r: ResolutionResponse): Promise<void> {
    if (this.annotationForm.invalid) {
      this.annotationForm.markAllAsTouched();
      return;
    }
    const v = this.annotationForm.getRawValue();
    await this.run(async () => {
      await this.api.invoke(annotateResolution, {
        id: r.id,
        body: { date: v.date, kind: v.kind, text: v.text.trim() },
      });
      this.annotating.set(null);
      this.annotationForm.controls.text.reset();
      this.register.reload();
    });
  }

  protected async addCourt(): Promise<void> {
    if (this.courtForm.invalid) {
      this.courtForm.markAllAsTouched();
      return;
    }
    const v = this.courtForm.getRawValue();
    await this.run(async () => {
      await this.api.invoke(addCourtDecision, {
        id: this.communityId(),
        body: {
          decidedOn: v.decidedOn,
          title: v.title.trim(),
          wording: v.wording.trim(),
          result: v.result,
        },
      });
      this.courtForm.reset({ decidedOn: this.today, result: 'ACCEPTED' });
      this.register.reload();
    });
  }

  protected async createWritten(): Promise<void> {
    if (this.writtenForm.invalid) {
      this.writtenForm.markAllAsTouched();
      return;
    }
    const v = this.writtenForm.getRawValue();
    await this.run(async () => {
      const created = await this.api.invoke(createWrittenResolution, {
        id: this.communityId(),
        body: {
          title: v.title.trim(),
          proposal: v.proposal.trim(),
          majorityAllowed: v.majorityAllowed,
        },
      });
      this.writtenForm.reset();
      this.written.reload();
      this.selected.set(created);
    });
  }

  protected async openWritten(w: WrittenResolutionResponse): Promise<void> {
    this.byPost.set([]);
    this.selected.set(await this.api.invoke(getWrittenResolution, { id: w.id }));
  }

  protected async consent(
    w: WrittenResolutionResponse,
    contactId: number,
    consent: boolean,
  ): Promise<void> {
    await this.run(async () => {
      this.selected.set(
        await this.api.invoke(recordConsent, {
          id: w.id,
          contactId,
          body: { consent, receivedOn: this.today },
        }),
      );
    });
  }

  protected async send(w: WrittenResolutionResponse): Promise<void> {
    await this.run(async () => {
      const sent = await this.api.invoke(sendWrittenResolution, { id: w.id });
      this.byPost.set(sent.byPost);
      this.selected.set(sent.resolution);
    });
  }

  protected async closeWritten(w: WrittenResolutionResponse): Promise<void> {
    await this.run(async () => {
      this.selected.set(
        await this.api.invoke(closeWrittenResolution, { id: w.id, body: { version: w.version } }),
      );
      this.written.reload();
      this.register.reload();
    });
  }

  protected async downloadRegister(): Promise<void> {
    const content = await this.api.invoke(downloadResolutionRegister, { id: this.communityId() });
    saveFile(new Blob([content], { type: 'application/pdf' }), 'Beschlusssammlung.pdf');
  }

  private async run(action: () => Promise<void>): Promise<void> {
    this.busy.set(true);
    try {
      await action();
      this.feedback.saved();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.register.reload());
    } finally {
      this.busy.set(false);
    }
  }
}
