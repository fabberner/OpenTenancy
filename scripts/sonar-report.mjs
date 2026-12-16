// The open findings of a SonarQube project as Markdown (requirement 107), written by scripts/sonar-local.sh to
// docs/developer/sonar-baseline.md:  node scripts/sonar-report.mjs URL TOKEN PROJECT
// Lists every reliability and security issue and every security hotspot to review; maintainability issues are counted
// by severity and rule (they are fixed when the code is touched, decision 325).
const [url, token, project] = process.argv.slice(2);
const auth = { Authorization: `Basic ${Buffer.from(`${token}:`).toString('base64')}` };

async function get(path, params) {
  const query = new URLSearchParams(params).toString();
  const response = await fetch(`${url}${path}?${query}`, { headers: auth });
  if (!response.ok) {
    throw new Error(`${path}: ${response.status}`);
  }
  return response.json();
}

async function all(path, params, key) {
  const items = [];
  for (let page = 1; ; page++) {
    const result = await get(path, { ...params, p: page, ps: 500 });
    items.push(...result[key]);
    if (items.length >= result.paging.total || result[key].length === 0) {
      return items;
    }
  }
}

const file = (component) => component.replace(`${project}:`, '');
const quality = (issue) => issue.impacts?.[0]?.softwareQuality ?? issue.type;
const severity = (issue) => issue.impacts?.[0]?.severity ?? issue.severity;

const issues = await all(
  '/api/issues/search',
  { components: project, issueStatuses: 'OPEN,CONFIRMED', additionalFields: '_all' },
  'issues',
);
const hotspots = await all('/api/hotspots/search', { project, status: 'TO_REVIEW' }, 'hotspots');
const measures = await get('/api/measures/component', {
  component: project,
  metricKeys: 'ncloc,coverage,duplicated_lines_density',
});
const metric = (key) => measures.component.measures.find((m) => m.metric === key)?.value ?? '–';

const reliability = issues.filter((i) => quality(i) === 'RELIABILITY');
const security = issues.filter((i) => quality(i) === 'SECURITY');
const maintainability = issues.filter((i) => quality(i) === 'MAINTAINABILITY');

const lines = [];
lines.push(
  '# SonarQube baseline',
  '',
  `Local scan of ${new Date().toISOString().slice(0, 10)} with SonarQube Community Build (requirement 107, ` +
    '`scripts/sonar-local.sh`). Quality profile "Sonar way".',
  '',
  '| Measure | Value |',
  '|---|---|',
  `| Lines of code | ${metric('ncloc')} |`,
  `| Coverage | ${metric('coverage')} % |`,
  `| Duplicated lines | ${metric('duplicated_lines_density')} % |`,
  `| Reliability issues (bugs) | ${reliability.length} |`,
  `| Security issues (vulnerabilities) | ${security.length} |`,
  `| Security hotspots to review | ${hotspots.length} |`,
  `| Maintainability issues (code smells) | ${maintainability.length} |`,
);

function table(title, list) {
  lines.push(
    '',
    `## ${title}`,
    '',
  );
  if (list.length === 0) {
    lines.push('None.');
    return;
  }
  lines.push(
    '| Severity | Rule | Where | Message |',
    '|---|---|---|---|',
  );
  for (const issue of list) {
    lines.push(
      `| ${severity(issue)} | ${issue.rule} | \`${file(issue.component)}:${issue.line ?? ''}\` | ${issue.message.replaceAll('|', String.raw`\|`)} |`,
    );
  }
}
table('Reliability', reliability);
table('Security', security);

lines.push(
  '',
  '## Security hotspots',
  '',
);
if (hotspots.length === 0) {
  lines.push('None to review.');
} else {
  lines.push(
    '| Category | Where | Message |',
    '|---|---|---|',
  );
  for (const hotspot of hotspots) {
    lines.push(
      `| ${hotspot.securityCategory} | \`${file(hotspot.component)}:${hotspot.line ?? ''}\` | ${hotspot.message.replaceAll('|', String.raw`\|`)} |`,
    );
  }
}

lines.push(
  '',
  '## Maintainability by rule',
  '',
);
const byRule = new Map();
for (const issue of maintainability) {
  const entry = byRule.get(issue.rule) ?? { count: 0, message: issue.message, severity: severity(issue) };
  entry.count++;
  byRule.set(issue.rule, entry);
}
lines.push(
  '| Rule | Severity | Count | Example |',
  '|---|---|---|---|',
);
for (const [rule, entry] of [...byRule].sort((a, b) => b[1].count - a[1].count)) {
  lines.push(`| ${rule} | ${entry.severity} | ${entry.count} | ${entry.message.replaceAll('|', String.raw`\|`)} |`);
}
console.log(lines.join('\n'));
