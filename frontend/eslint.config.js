// @ts-check
const eslint = require('@eslint/js');
const { defineConfig } = require('eslint/config');
const tseslint = require('typescript-eslint');
const angular = require('angular-eslint');

module.exports = defineConfig([
  // Generated API client (ADR-012).
  { ignores: ['src/app/api/'] },
  {
    files: ['**/*.ts'],
    extends: [
      eslint.configs.recommended,
      tseslint.configs.recommended,
      tseslint.configs.stylistic,
      angular.configs.tsRecommended,
    ],
    processor: angular.createProcessor(),
    rules: {
      '@angular-eslint/directive-selector': [
        'error',
        {
          type: 'attribute',
          prefix: 'ot',
          style: 'camelCase',
        },
      ],
      '@angular-eslint/component-selector': [
        'error',
        {
          type: 'element',
          prefix: 'ot',
          style: 'kebab-case',
        },
      ],
    },
  },
  // The application shell is the initial bundle: importing the API barrel (src/app/api/index.ts) there makes every
  // generated API function part of it, about 200 kB. Import from the files instead, types with "import type".
  {
    files: [
      'src/app/app*.ts',
      'src/app/core/**/*.ts',
      'src/app/help/**/*.ts',
      'src/app/pages/paperless/paperless-status.ts',
      'src/app/pages/tasks/task-badge.service.ts',
    ],
    ignores: ['**/*.spec.ts'],
    rules: {
      'no-restricted-imports': [
        'error',
        {
          patterns: [
            {
              regex: String.raw`^(\./|(\.\./)+)api$`,
              message:
                'The shell must not import the API barrel: use ../api/api, ../api/fn/... and "import type" from ../api/models/....',
            },
          ],
        },
      ],
    },
  },
  {
    files: ['**/*.html'],
    extends: [angular.configs.templateRecommended, angular.configs.templateAccessibility],
    rules: {},
  },
]);
