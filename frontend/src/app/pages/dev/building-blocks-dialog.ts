import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule } from '@angular/material/dialog';
import { TranslocoDirective } from '@jsverse/transloco';

/** A sample dialog of the building-blocks page (requirement 197): title, content, actions at the end. */
@Component({
  selector: 'ot-building-blocks-dialog',
  imports: [MatButtonModule, MatDialogModule, TranslocoDirective],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t; read: 'dev.blocks'">
      <h2 mat-dialog-title>{{ title }}</h2>
      <mat-dialog-content>
        <p>{{ t('dialogText') }}</p>
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button matButton type="button" mat-dialog-close>{{ t('cancel') }}</button>
        <button matButton="filled" type="button" mat-dialog-close>{{ t('save') }}</button>
      </mat-dialog-actions>
    </ng-container>
  `,
})
export class BuildingBlocksDialog {
  protected readonly title = inject<string>(MAT_DIALOG_DATA);
}
