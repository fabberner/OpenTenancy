import {
  ChangeDetectionStrategy,
  Component,
  ElementRef,
  computed,
  effect,
  inject,
  input,
  resource,
  signal,
  untracked,
  viewChild,
} from '@angular/core';
import { SessionService } from '../core/auth/session.service';
import { toSignal } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatListModule } from '@angular/material/list';
import { MatMenuModule } from '@angular/material/menu';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { MarkdownComponent } from 'ngx-markdown';

import {
  HELP_GROUPS,
  HELP_START_CHAPTER,
  HelpArea,
  HelpChapter,
  helpBasePath,
  helpChapter,
  helpChapters,
} from './help-chapters';
import { Api } from '../api/api';
import { getSystemAbout } from '../api/fn/system/get-system-about';
import { HelpContentService, HelpSearchHit } from './help-content.service';
import { enhanceRenderedHelp, prepareMarkdown } from './help-markdown';
import { PAGE_TOURS, PageTourName } from '../core/tour/tour-steps';
import { TourService } from '../core/tour/tour.service';
import { Notice } from '../core/layout/notice';
import { EmptyState } from '../core/layout/empty-state';

interface TocEntry {
  readonly anchor: string;
  readonly title: string;
}

/**
 * Help area (requirement 033): chapter list with search, the chapter rendered by ngx-markdown and the table of
 * contents of the chapter. Used for the staff help (`/help`) and the portal help (`/portal/help`, route data
 * `helpArea: 'portal'`).
 */
@Component({
  selector: 'ot-help-page',
  imports: [
    EmptyState,
    Notice,
    RouterLink,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatListModule,
    MatMenuModule,
    MatProgressBarModule,
    MatSelectModule,
    MarkdownComponent,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  // Links in the rendered chapter are focusable anchors; Enter on them fires click as well.
  host: { '(click)': 'followLink($event)' },
  templateUrl: './help-page.html',
  styleUrl: './help-page.scss',
})
export class HelpPage {
  private readonly content = inject(HelpContentService);
  private readonly router = inject(Router);
  private readonly transloco = inject(TranslocoService);
  private readonly api = inject(Api);

  /**
   * The installed version (requirement 080) and the source of this version (requirement 101); empty while loading
   * or if unavailable.
   */
  protected readonly about = resource({
    loader: () => this.api.invoke(getSystemAbout),
  });

  /** Route parameter; the start chapter when absent. */
  readonly chapter = input<string>();
  /** Route data `helpArea`: staff help (default) or portal help; bound from the route, so undefined when absent. */
  readonly helpArea = input<HelpArea>();
  /** Route data `helpAudiences` of a portal reader (decision 117); absent shows every section. */
  readonly helpAudiences = input<readonly string[] | null>();

  protected readonly area = computed<HelpArea>(() => this.helpArea() ?? 'staff');
  protected readonly audiences = computed(() => this.helpAudiences() ?? null);

  private readonly article = viewChild<ElementRef<HTMLElement>>('article');

  protected readonly language = toSignal(this.transloco.langChanges$, {
    initialValue: this.transloco.getActiveLang(),
  });
  private readonly fragment = toSignal(inject(ActivatedRoute).fragment, { initialValue: null });

  protected readonly basePath = computed(() => helpBasePath(this.area()));
  private readonly tour = inject(TourService);
  private readonly session = inject(SessionService);
  protected readonly pageTourNames = PAGE_TOURS;
  /** Without chapter: "Getting started", in the portal the first chapter of the reader. */
  protected readonly chapterId = computed(
    () =>
      this.chapter() ??
      (this.area() === 'portal'
        ? (helpChapters('portal', this.audiences())[0]?.id ?? '')
        : HELP_START_CHAPTER),
  );
  protected readonly current = computed(() =>
    helpChapter(this.chapterId(), this.area(), this.audiences()),
  );
  protected readonly groups = computed(() => {
    const chapters = helpChapters(this.area(), this.audiences());
    return HELP_GROUPS.map((group) => ({
      group,
      chapters: chapters.filter((chapter) => chapter.group === group),
    })).filter((entry) => entry.chapters.length > 0);
  });

  protected readonly source = resource({
    params: () => {
      const chapter = this.current();
      return chapter ? { language: this.language(), id: chapter.id } : undefined;
    },
    loader: async ({ params }) => {
      const [text, mobile] = await Promise.all([
        this.content.load(params.language, params.id),
        this.content.mobileVariants(),
      ]);
      return { text, mobile };
    },
  });

  protected readonly markdown = computed(() =>
    this.source.hasValue()
      ? prepareMarkdown(this.source.value().text, {
          language: this.language(),
          area: this.area(),
          audiences: this.audiences(),
        })
      : '',
  );

  protected readonly toc = signal<TocEntry[]>([]);

  protected readonly query = signal('');
  protected readonly hits = resource({
    params: () => {
      const query = this.query().trim();
      return query.length > 1 ? { query, language: this.language() } : undefined;
    },
    loader: ({ params }) =>
      this.content.search(params.query, params.language, this.area(), untracked(this.audiences)),
  });

  constructor() {
    // A link to another section of the same chapter only changes the fragment.
    effect(() => {
      this.fragment();
      untracked(() => this.scrollToFragment());
    });
  }

  /** Called by ngx-markdown after the chapter is in the DOM. */
  protected rendered(): void {
    const article = this.article()?.nativeElement;
    if (!article) {
      return;
    }
    enhanceRenderedHelp(article, this.source.hasValue() ? this.source.value().mobile : new Set());
    this.toc.set(
      Array.from(article.querySelectorAll<HTMLElement>('h2[id]')).map((heading) => ({
        anchor: heading.id,
        title: heading.textContent?.trim() ?? '',
      })),
    );
    this.scrollToFragment();
  }

  /** Links inside the chapter (`/help/…`) navigate in the application instead of reloading the page. */
  protected followLink(event: MouseEvent): void {
    const link = (event.target as HTMLElement | null)?.closest('.help-markdown a');
    const href = link?.getAttribute('href');
    if (href?.startsWith('/') && !event.ctrlKey && !event.metaKey && !event.shiftKey) {
      event.preventDefault();
      void this.router.navigateByUrl(href);
    }
  }

  protected openChapter(chapter: HelpChapter | string): void {
    const id = typeof chapter === 'string' ? chapter : chapter.id;
    void this.router.navigate([this.basePath(), id]);
  }

  protected openHit(hit: HelpSearchHit): void {
    this.query.set('');
    void this.router.navigate([this.basePath(), hit.chapter.id], {
      fragment: hit.anchor ?? undefined,
    });
  }

  protected search(value: string): void {
    this.query.set(value);
  }

  protected reload(): void {
    this.source.reload();
  }

  private scrollToFragment(): void {
    const article = this.article()?.nativeElement;
    const fragment = this.fragment();
    if (!article) {
      return;
    }
    const target = fragment
      ? Array.from(article.querySelectorAll('[id]')).find((element) => element.id === fragment)
      : undefined;
    // scrollIntoView is missing in the test DOM.
    if (target) {
      target.scrollIntoView?.({ block: 'start' });
    } else if (!fragment) {
      article.scrollIntoView?.({ block: 'start' });
    }
  }

  /** Starts the interactive tour with the steps of the current display (requirement 052). */
  protected startTour(): void {
    void this.tour.start(this.area() === 'portal' ? 'portal' : 'staff');
  }

  /** The chapter where the start tour was ended, to continue there (requirement 140). */
  protected readonly continueChapter = computed(() => {
    const progress = this.session.tourProgress();
    const chapter = progress ? this.tour.chapterOf(progress) : null;
    return chapter ? this.transloco.translate('tour.chapters.' + chapter) : null;
  });

  protected continueTour(): void {
    const progress = this.session.tourProgress();
    if (progress) {
      void this.tour.start('staff', progress);
    }
  }

  /** Starts the tour of a main page; it opens the page first (requirement 127). */
  protected startPageTour(name: PageTourName): void {
    void this.tour.startPage(name);
  }
}
