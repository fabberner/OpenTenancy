import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  input,
  numberAttribute,
  resource,
  signal,
} from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatChipsModule } from '@angular/material/chips';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatMenuModule } from '@angular/material/menu';
import { MatTableModule } from '@angular/material/table';
import { MatTooltipModule } from '@angular/material/tooltip';
import { Router, RouterLink } from '@angular/router';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { firstValueFrom } from 'rxjs';

import {
  Api,
  ApplicantResponse,
  cancelListingViewing,
  downloadListingExpose,
  getApplicantLink,
  getListing,
  getListingAdText,
  getListingLink,
  inviteListingApplicants,
  listListingApplicants,
  listListingViewings,
  publishListing,
  requestApplicantDisclosure,
  requestApplicantDocuments,
  sendListingRejections,
  setApplicantStatus,
  stopListing,
  withdrawListing,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { confirm } from '../../core/dialog/confirm-dialog';
import { saveFile } from '../../core/files/save-file';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { formatDate, formatDateTime, formatInstantDate, formatMoney } from '../../core/format';
import { PageHeader } from '../../core/layout/page-header';
import { HelpLink } from '../../help/help-link';
import { ListingDialog, ListingDialogData } from './listing-dialog';
import {
  AdTextDialog,
  ApplicantAddDialog,
  ApplicantDialog,
  ApplicantSelectDialog,
  ViewingDialog,
} from './reletting-dialogs';
import { firstViewingDay, openApplicant } from './reletting';
import { Notify } from '../../core/notify';
import { dialogSize } from '../../core/dialog/dialog-size';
import { SectionHeader } from '../../core/layout/section-header';
import { Status } from '../../core/status/status';
import { Notice } from '../../core/layout/notice';
import { EmptyState } from '../../core/layout/empty-state';

/**
 * A listing (requirement 180): publication (exposé, ad text, public page), viewing slots and the applicants with
 * their stages up to the selection.
 */
@Component({
  selector: 'ot-listing-page',
  imports: [
    EmptyState,
    Notice,
    Status,
    SectionHeader,
    HelpLink,
    MatButtonModule,
    MatCardModule,
    MatCheckboxModule,
    MatChipsModule,
    MatIconModule,
    MatMenuModule,
    MatTableModule,
    MatTooltipModule,
    PageHeader,
    RouterLink,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './listing-page.html',
  styleUrl: './listing-page.scss',
})
export class ListingPage {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly router = inject(Router);
  private readonly notify = inject(Notify);
  private readonly feedback = inject(SaveFeedback);
  private readonly transloco = inject(TranslocoService);
  protected readonly currentUser = inject(CurrentUserService);
  private readonly language = toSignal(this.transloco.langChanges$, {
    initialValue: this.transloco.getActiveLang(),
  });

  readonly id = input.required({ transform: numberAttribute });

  protected readonly listing = resource({
    params: () => ({ id: this.id() }),
    loader: ({ params }) => this.api.invoke(getListing, params),
  });
  protected readonly link = resource({
    params: () => ({ id: this.id(), online: this.listing.value()?.online }),
    loader: async ({ params }) =>
      params.online ? (await this.api.invoke(getListingLink, { id: params.id })).link : undefined,
  });
  protected readonly viewings = resource({
    params: () => ({ id: this.id() }),
    loader: ({ params }) => this.api.invoke(listListingViewings, params),
  });
  protected readonly applicants = resource({
    params: () => ({ id: this.id() }),
    loader: ({ params }) => this.api.invoke(listListingApplicants, params),
  });

  protected readonly open = computed(() => {
    const status = this.listing.value()?.status;
    return status === 'DRAFT' || status === 'PUBLISHED';
  });
  protected readonly canEdit = computed(() => this.currentUser.canEditMasterData() && this.open());
  protected readonly selected = signal<number[]>([]);
  protected readonly columns = ['select', 'name', 'status', 'viewing', 'createdAt', 'actions'];

  protected date(value: string): string {
    return formatDate(value, this.language());
  }

  protected instantDate(value: string): string {
    return formatInstantDate(value, this.language());
  }

  protected money(value: number | undefined): string {
    return value === undefined ? '–' : formatMoney(value, this.language());
  }

  protected dateTime(value: string): string {
    return formatDateTime(value, this.language());
  }

  protected viewingOf(a: ApplicantResponse): string {
    const v = (this.viewings.value() ?? []).find((x) => x.id === a.viewingId);
    return v ? this.dateTime(v.startsAt) : '–';
  }

  protected toggle(id: number): void {
    this.selected.update((s) => (s.includes(id) ? s.filter((x) => x !== id) : [...s, id]));
  }

  protected readonly openApplicant = openApplicant;
  /** A changed applicant (new version) gets a new row. */
  protected readonly trackApplicant = (_: number, a: ApplicantResponse) => `${a.id}:${a.version}`;

  private reload(): void {
    this.listing.reload();
    this.viewings.reload();
    this.applicants.reload();
  }

  // Listing actions

  protected async edit(): Promise<void> {
    const l = this.listing.value()!;
    const saved = await firstValueFrom(
      this.dialog
        .open<ListingDialog, ListingDialogData, number>(ListingDialog, {
          data: {
            unitId: l.unitId,
            propertyId: l.propertyId,
            data: l.data,
            listingId: l.id,
            version: l.version,
          },
          ...dialogSize('l'),
        })
        .afterClosed(),
    );
    if (saved) {
      this.listing.reload();
    }
  }

  protected async publish(): Promise<void> {
    await this.run(async () => {
      const { link } = await this.api.invoke(publishListing, { id: this.id() });
      this.listing.reload();
      if (link) {
        await navigator.clipboard?.writeText(link).catch(() => undefined);
        this.notify.confirm(this.transloco.translate('reletting.publication.published'));
      }
    });
  }

  protected async stop(): Promise<void> {
    if (
      await confirm(this.dialog, {
        titleKey: 'reletting.publication.stop',
        messageKey: 'reletting.publication.stopText',
        confirmKey: 'reletting.publication.stop',
      })
    ) {
      await this.run(async () => {
        await this.api.invoke(stopListing, { id: this.id() });
        this.listing.reload();
      });
    }
  }

  protected async copyLink(): Promise<void> {
    const link = this.link.value();
    if (link) {
      await navigator.clipboard?.writeText(link);
      this.notify.confirm(this.transloco.translate('reletting.adText.copied'));
    }
  }

  protected async adText(): Promise<void> {
    await this.run(async () => {
      const { text } = await this.api.invoke(getListingAdText, { id: this.id() });
      this.dialog.open(AdTextDialog, { data: { text }, ...dialogSize('m') });
    });
  }

  protected async expose(): Promise<void> {
    await this.run(async () => {
      const l = this.listing.value()!;
      saveFile(await this.api.invoke(downloadListingExpose, { id: l.id }), `${l.data.title}.pdf`);
    });
  }

  protected async withdraw(): Promise<void> {
    if (
      await confirm(this.dialog, {
        titleKey: 'reletting.withdraw',
        messageKey: 'reletting.withdrawText',
        confirmKey: 'reletting.withdraw',
      })
    ) {
      await this.run(async () => {
        await this.api.invoke(withdrawListing, { id: this.id() });
        this.reload();
      });
    }
  }

  // Viewings

  protected async offerViewing(): Promise<void> {
    const day = firstViewingDay(
      this.listing.value()?.data.availableFrom,
      new Date().toISOString().slice(0, 10),
    );
    const saved = await firstValueFrom(
      this.dialog
        .open(ViewingDialog, {
          data: { listingId: this.id(), day },
          ...dialogSize('s'),
        })
        .afterClosed(),
    );
    if (saved) {
      this.viewings.reload();
    }
  }

  protected async cancelViewing(viewingId: number): Promise<void> {
    if (
      await confirm(this.dialog, {
        titleKey: 'reletting.viewings.cancel',
        messageKey: 'reletting.viewings.cancelText',
        confirmKey: 'reletting.viewings.cancel',
      })
    ) {
      await this.run(async () => {
        await this.api.invoke(cancelListingViewing, { id: this.id(), viewingId });
        this.viewings.reload();
        this.applicants.reload();
      });
    }
  }

  // Applicants

  protected async addApplicant(): Promise<void> {
    const saved = await firstValueFrom(
      this.dialog
        .open(ApplicantAddDialog, {
          data: { listingId: this.id() },
          ...dialogSize('s'),
        })
        .afterClosed(),
    );
    if (saved) {
      this.applicants.reload();
    }
  }

  protected async invite(ids: number[] = this.selected()): Promise<void> {
    await this.run(async () => {
      const { count } = await this.api.invoke(inviteListingApplicants, {
        id: this.id(),
        body: { applicantIds: ids },
      });
      this.selected.set([]);
      this.applicants.reload();
      this.notify.confirm(this.transloco.translate('reletting.applicants.invited', { count }));
    });
  }

  /** The applicant's personal link, e.g. for an applicant on the phone. */
  protected async copyApplicantLink(a: ApplicantResponse): Promise<void> {
    await this.run(async () => {
      const { link } = await this.api.invoke(getApplicantLink, { id: a.id });
      if (link) {
        await navigator.clipboard?.writeText(link);
        this.notify.confirm(this.transloco.translate('reletting.adText.copied'));
      }
    });
  }

  protected async details(a: ApplicantResponse): Promise<void> {
    const saved = await firstValueFrom(
      this.dialog
        .open(ApplicantDialog, {
          data: { applicant: a, canEdit: this.currentUser.canEditMasterData() },
          ...dialogSize('m'),
        })
        .afterClosed(),
    );
    if (saved) {
      this.applicants.reload();
    }
  }

  protected async setStatus(
    a: ApplicantResponse,
    status: ApplicantResponse['status'],
  ): Promise<void> {
    await this.run(async () => {
      await this.api.invoke(setApplicantStatus, { id: a.id, body: { status, version: a.version } });
      this.applicants.reload();
    });
  }

  protected async requestDisclosure(a: ApplicantResponse): Promise<void> {
    await this.run(async () => {
      await this.api.invoke(requestApplicantDisclosure, { id: a.id });
      this.applicants.reload();
      this.notify.confirm(this.transloco.translate('reletting.applicants.requested'));
    });
  }

  protected async requestDocuments(a: ApplicantResponse): Promise<void> {
    await this.run(async () => {
      await this.api.invoke(requestApplicantDocuments, { id: a.id });
      this.applicants.reload();
      this.notify.confirm(this.transloco.translate('reletting.applicants.requested'));
    });
  }

  protected async select(a: ApplicantResponse): Promise<void> {
    const leaseId = await firstValueFrom(
      this.dialog
        .open(ApplicantSelectDialog, {
          data: { applicantId: a.id, name: `${a.firstName} ${a.lastName}` },
          ...dialogSize('m'),
        })
        .afterClosed(),
    );
    if (leaseId) {
      this.reload();
      const ref = this.notify.withAction(
        this.transloco.translate('reletting.select.done'),
        this.transloco.translate('reletting.select.openLease'),
      );
      ref.onAction().subscribe(() => void this.router.navigate(['/leases', leaseId]));
    }
  }

  protected async rejections(): Promise<void> {
    if (
      await confirm(this.dialog, {
        titleKey: 'reletting.rejections.title',
        messageKey: 'reletting.rejections.text',
        confirmKey: 'reletting.rejections.send',
      })
    ) {
      await this.run(async () => {
        const { count } = await this.api.invoke(sendListingRejections, { id: this.id() });
        this.applicants.reload();
        this.notify.confirm(this.transloco.translate('reletting.rejections.sent', { count }));
      });
    }
  }

  protected readonly openCount = computed(
    () => (this.applicants.value() ?? []).filter((a) => openApplicant(a.status)).length,
  );

  private async run(action: () => Promise<void>): Promise<void> {
    try {
      await action();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.reload());
    }
  }
}
