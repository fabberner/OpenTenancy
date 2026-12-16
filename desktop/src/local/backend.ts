import { type ChildProcess, spawn } from 'node:child_process';
import { createWriteStream } from 'node:fs';

import { waitFor } from './ports';

export interface BackendOptions {
  readonly java: string;
  readonly jar: string;
  readonly port: number;
  readonly env: Readonly<Record<string, string>>;
  readonly log: string;
}

/**
 * The backend of the desktop app: the server's jar with the profile "desktop" on the bundled Java runtime,
 * listening only on 127.0.0.1 (requirement 100). Its output goes to a log file in the data folder.
 */
export class Backend {
  private child?: ChildProcess;
  private exited = false;

  constructor(private readonly options: BackendOptions) {}

  get url(): string {
    return `http://127.0.0.1:${this.options.port}`;
  }

  /** Starts the backend and waits until its health check answers (migrations included). */
  async start(timeoutMs = 180_000): Promise<void> {
    const log = createWriteStream(this.options.log, { flags: 'a', mode: 0o600 });
    this.child = spawn(
      this.options.java,
      [
        '-Xmx768m',
        '-XX:+UseSerialGC',
        '-jar',
        this.options.jar,
        '--spring.profiles.active=desktop',
      ],
      {
        env: {
          ...minimalEnvironment(),
          ...this.options.env,
          SERVER_PORT: String(this.options.port),
        },
        stdio: ['ignore', 'pipe', 'pipe'],
        windowsHide: true,
      },
    );
    this.child.stdout?.pipe(log);
    this.child.stderr?.pipe(log);
    this.child.on('exit', () => (this.exited = true));
    await waitFor(async () => {
      if (this.exited) {
        throw new Error('The backend stopped during the start');
      }
      const response = await fetch(`${this.url}/actuator/health`);
      return response.ok;
    }, timeoutMs).catch((error: unknown) => {
      this.child?.kill();
      throw error;
    });
  }

  /** Stops the backend; after 20 seconds it is killed. */
  async stop(): Promise<void> {
    const child = this.child;
    if (!child || this.exited) {
      return;
    }
    const done = new Promise<void>((resolve) => child.once('exit', () => resolve()));
    child.kill('SIGTERM');
    const timer = setTimeout(() => child.kill('SIGKILL'), 20_000);
    await done;
    clearTimeout(timer);
  }
}

/** Only what Java needs from the environment; no variables of the user's shell reach the backend's settings. */
function minimalEnvironment(): Record<string, string> {
  const keep = [
    'PATH',
    'SystemRoot',
    'TEMP',
    'TMP',
    'TMPDIR',
    'HOME',
    'USERPROFILE',
    'LANG',
    'LC_ALL',
  ];
  return Object.fromEntries(
    keep
      .filter((name) => process.env[name] !== undefined)
      .map((name) => [name, process.env[name] as string]),
  );
}
