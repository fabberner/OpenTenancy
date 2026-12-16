import { moveItemInArray } from '@angular/cdk/drag-drop';

import { CostTypeResponse, StatementPositionDto } from '../../api';

/** A statement position while it is edited (requirement 074). */
export interface EditablePosition {
  readonly nameDe: string;
  readonly nameEn: string;
  readonly costTypeIds: readonly number[];
  readonly consistent?: boolean;
}

/** The positions of a response as editable copies. */
export function editable(positions: readonly StatementPositionDto[]): EditablePosition[] {
  return positions.map((p) => ({
    nameDe: p.nameDe,
    nameEn: p.nameEn,
    costTypeIds: [...p.costTypeIds],
    consistent: p.consistent,
  }));
}

/** The request body: positions without cost types are dropped, the names trimmed. */
export function positionsRequest(positions: readonly EditablePosition[]): {
  positions: StatementPositionDto[];
} {
  return {
    positions: positions
      .filter((p) => p.costTypeIds.length > 0)
      .map((p) => ({
        nameDe: p.nameDe.trim(),
        nameEn: p.nameEn.trim() || p.nameDe.trim(),
        costTypeIds: [...p.costTypeIds],
      })),
  };
}

/** Whether every position with cost types has a German name. */
export function positionsComplete(positions: readonly EditablePosition[]): boolean {
  return positions.every((p) => p.costTypeIds.length === 0 || p.nameDe.trim().length > 0);
}

/**
 * Cost types for a position: its own and the active ones of operating and heating costs (requirement 067)
 * not in another position.
 */
export function unusedCostTypes(
  positions: readonly EditablePosition[],
  costTypes: readonly CostTypeResponse[],
  index: number,
): CostTypeResponse[] {
  const used = new Set(positions.flatMap((p, i) => (i === index ? [] : p.costTypeIds)));
  const own = new Set(positions[index]?.costTypeIds ?? []);
  return costTypes.filter(
    (c) => own.has(c.id) || (c.active && c.apportionableGroup && !used.has(c.id)),
  );
}

/** The positions with one moved to a new place. */
export function movePosition(
  positions: readonly EditablePosition[],
  from: number,
  to: number,
): EditablePosition[] {
  const copy = [...positions];
  moveItemInArray(copy, from, to);
  return copy;
}

/** The name of a position in the language of the user (German for German, English otherwise). */
export function positionName(
  item: { positionNameDe?: string | null; positionNameEn?: string | null },
  lang: string,
): string {
  return (lang === 'de' ? item.positionNameDe : item.positionNameEn) ?? item.positionNameDe ?? '';
}
