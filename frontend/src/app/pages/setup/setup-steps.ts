import { SetupResponse } from '../../api';

export type SetupStep = SetupResponse['steps'][number];

/** The steps of the setup assistant in their order (decision 407); "done" follows them. */
export const SETUP_STEPS: readonly SetupStep[] = ['ORGANIZATION', 'USERS', 'TEMPLATES', 'EMAIL'];
