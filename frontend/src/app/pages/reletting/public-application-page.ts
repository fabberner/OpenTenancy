import { ChangeDetectionStrategy, Component, inject, input, resource, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatRadioModule } from '@angular/material/radio';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';

import {
  Api,
  PublicDisclosureDto,
  bookPublicViewing,
  getPublicApplication,
  savePublicDisclosure,
  uploadPublicApplicationDocument,
  withdrawPublicApplication,
} from '../../api';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';
import { problemOf } from '../../core/forms/problem';
import { formatDate, formatDateTime } from '../../core/format';
import { PublicListingView } from './public-listing-view';

export const EMPLOYMENTS = [
  'EMPLOYED',
  'SELF_EMPLOYED',
  'CIVIL_SERVANT',
  'STUDENT',
  'RETIRED',
  'OTHER',
] as const;
export const PETS = ['NONE', 'SMALL', 'DOG', 'CAT', 'OTHER'] as const;
export const DOCUMENT_KINDS = ['INCOME', 'CREDIT', 'LANDLORD', 'OTHER'] as const;

/**
 * The applicant's page by personal link (requirement 180, decisions 502–503): status, viewing booking, the
 * self-disclosure when asked (stage 2), the proofs when asked (stage 3) and withdrawing.
 */
@Component({
  selector: 'ot-public-application-page',
  imports: [
    DATE_PICKER,
    FormsModule,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatProgressBarModule,
    MatRadioModule,
    MatSelectModule,
    PublicListingView,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './public-application-page.html',
  styleUrl: './public-pages.scss',
})
export class PublicApplicationPage {
  private readonly api = inject(Api);
  private readonly transloco = inject(TranslocoService);
  private readonly language = toSignal(this.transloco.langChanges$, {
    initialValue: this.transloco.getActiveLang(),
  });

  readonly token = input.required<string>();

  protected readonly employments = EMPLOYMENTS;
  protected readonly pets = PETS;
  protected readonly documentKinds = DOCUMENT_KINDS;

  protected readonly application = resource({
    params: () => ({ token: this.token() }),
    loader: async ({ params }) => {
      const a = await this.api.invoke(getPublicApplication, params);
      this.disclosure = { ...(a.disclosure ?? { children: 0 }) };
      return a;
    },
  });
  protected disclosure: PublicDisclosureDto = {};
  protected kind: (typeof DOCUMENT_KINDS)[number] = 'INCOME';
  protected readonly message = signal<string | null>(null);
  protected readonly busy = signal(false);
  protected readonly confirmWithdraw = signal(false);

  protected dateTime(value: string): string {
    return formatDateTime(value, this.language());
  }

  protected date(value: string): string {
    return formatDate(value, this.language());
  }

  protected disclosureComplete(): boolean {
    const d = this.disclosure;
    return (
      !!d.adults &&
      d.adults >= 1 &&
      d.netIncome !== undefined &&
      d.netIncome !== null &&
      !!d.employment &&
      !!d.pets
    );
  }

  protected async book(viewingId: number | null): Promise<void> {
    await this.run('booked', () =>
      this.api.invoke(bookPublicViewing, {
        token: this.token(),
        body: { viewingId: viewingId ?? undefined },
      }),
    );
  }

  protected async saveDisclosure(subsidized: boolean): Promise<void> {
    const d = this.disclosure;
    await this.run('disclosed', () =>
      this.api.invoke(savePublicDisclosure, {
        token: this.token(),
        body: {
          adults: d.adults,
          children: d.children ?? 0,
          netIncome: d.netIncome,
          employment: d.employment,
          pets: d.pets,
          wbs: subsidized ? d.wbs : undefined,
          wbsValidUntil: subsidized && d.wbs ? d.wbsValidUntil : undefined,
        },
      }),
    );
  }

  protected async upload(input: HTMLInputElement): Promise<void> {
    const file = input.files?.[0];
    input.value = '';
    if (!file) {
      return;
    }
    await this.run('uploaded', () =>
      this.api.invoke(uploadPublicApplicationDocument, {
        token: this.token(),
        kind: this.kind,
        body: { file },
      }),
    );
  }

  protected async withdraw(): Promise<void> {
    await this.run('withdrawn', () =>
      this.api.invoke(withdrawPublicApplication, { token: this.token() }),
    );
    this.confirmWithdraw.set(false);
  }

  private async run(done: string, action: () => Promise<unknown>): Promise<void> {
    this.busy.set(true);
    this.message.set(null);
    try {
      await action();
      this.message.set(done);
      this.application.reload();
    } catch (error) {
      const problem = problemOf(error);
      this.message.set(
        problem?.code === 'VIEWING_FULL'
          ? 'full'
          : problem?.status === 400
            ? 'invalid'
            : problem?.status === 429
              ? 'tooMany'
              : 'failed',
      );
    } finally {
      this.busy.set(false);
    }
  }
}
