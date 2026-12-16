import { MeterResponse, ReadingResponse } from '../../api';

export type MeterType = MeterResponse['type'];
export type MeasurementUnit = MeterResponse['measurementUnit'];
export type ReadingReason = ReadingResponse['reason'];

export const METER_TYPES: readonly MeterType[] = [
  'COLD_WATER',
  'HOT_WATER',
  'WATER',
  'HEATING',
  'HEAT_COST_ALLOCATOR',
  'ELECTRICITY',
  'GAS',
];

export const MEASUREMENT_UNITS: readonly MeasurementUnit[] = ['M3', 'KWH', 'UNITS'];

/** Reasons offered when recording a single reading; move-in/out readings come from the lease. */
export const READING_REASONS: readonly ReadingReason[] = [
  'REGULAR',
  'MOVE_IN',
  'MOVE_OUT',
  'SPECIAL',
];

/** A building (`b<id>`) or unit (`u<id>`) a meter can be installed in. */
export interface MeterPlace {
  readonly value: string;
  readonly label: string;
}
