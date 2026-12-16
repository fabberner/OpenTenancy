import {
  ChangeDetectionStrategy,
  Component,
  ElementRef,
  effect,
  input,
  output,
  viewChild,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { TranslocoDirective } from '@jsverse/transloco';

const WIDTH = 480;
const HEIGHT = 160;

/**
 * Signing on screen with finger, pen or mouse (decision 66), without external libraries: a canvas
 * with pointer events; every stroke emits the signature as PNG data URL.
 */
@Component({
  selector: 'ot-signature-pad',
  imports: [MatButtonModule, TranslocoDirective],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styles: `
    :host {
      display: block;
    }
    canvas {
      display: block;
      width: 100%;
      max-width: 480px;
      aspect-ratio: 3 / 1;
      border: 1px solid var(--mat-sys-outline);
      border-radius: var(--mat-sys-corner-small);
      background: #fff;
      touch-action: none;
      cursor: crosshair;
    }
  `,
  template: `
    <ng-container *transloco="let t">
      <canvas
        #canvas
        [attr.width]="width"
        [attr.height]="height"
        [attr.aria-label]="t('handover.signature.area')"
        data-testid="signature-canvas"
        (pointerdown)="start($event)"
        (pointermove)="move($event)"
        (pointerup)="end()"
        (pointerleave)="end()"
      ></canvas>
      @if (!disabled()) {
        <button matButton type="button" data-testid="signature-clear" (click)="clear()">
          {{ t('handover.signature.clear') }}
        </button>
      }
    </ng-container>
  `,
})
export class SignaturePad {
  /** A stored signature to show (PNG data URL). */
  readonly value = input<string | undefined>();
  readonly disabled = input(false);
  /** The new signature, or undefined after clearing. */
  readonly signed = output<string | undefined>();

  protected readonly width = WIDTH;
  protected readonly height = HEIGHT;
  /** Rendered inside the translation template, so it appears after the first change detection. */
  private readonly canvas = viewChild<ElementRef<HTMLCanvasElement>>('canvas');
  private drawing = false;

  constructor() {
    effect(() => {
      const value = this.value();
      const context = this.context();
      if (!context) {
        return;
      }
      context.clearRect(0, 0, WIDTH, HEIGHT);
      if (value) {
        const image = new Image();
        image.onload = () => context.drawImage(image, 0, 0, WIDTH, HEIGHT);
        image.src = value;
      }
    });
  }

  protected start(event: PointerEvent): void {
    const context = this.context();
    if (this.disabled() || !context) {
      return;
    }
    this.drawing = true;
    const { x, y } = this.point(event);
    context.lineWidth = 2.5;
    context.lineCap = 'round';
    context.strokeStyle = '#000';
    context.beginPath();
    context.moveTo(x, y);
  }

  protected move(event: PointerEvent): void {
    const context = this.context();
    if (!this.drawing || !context) {
      return;
    }
    const { x, y } = this.point(event);
    context.lineTo(x, y);
    context.stroke();
  }

  protected end(): void {
    if (!this.drawing) {
      return;
    }
    this.drawing = false;
    const canvas = this.canvas()?.nativeElement;
    if (canvas) {
      this.signed.emit(canvas.toDataURL('image/png'));
    }
  }

  protected clear(): void {
    this.context()?.clearRect(0, 0, WIDTH, HEIGHT);
    this.signed.emit(undefined);
  }

  private context(): CanvasRenderingContext2D | null {
    return this.canvas()?.nativeElement.getContext?.('2d') ?? null;
  }

  /** The pointer position in canvas coordinates (the canvas is scaled by CSS). */
  private point(event: PointerEvent): { x: number; y: number } {
    const rect = this.canvas()!.nativeElement.getBoundingClientRect();
    return {
      x: ((event.clientX - rect.left) * WIDTH) / (rect.width || WIDTH),
      y: ((event.clientY - rect.top) * HEIGHT) / (rect.height || HEIGHT),
    };
  }
}
