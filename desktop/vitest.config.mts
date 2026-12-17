import { defineConfig } from 'vitest/config';

// The tests give local times in Central European time (daytime.spec.ts); CI runners run in UTC. Set here rather
// than in the npm script so it works on the Windows runner too; the workers inherit it.
process.env.TZ = 'Europe/Berlin';

export default defineConfig({ test: { include: ['test/**/*.spec.ts'] } });
