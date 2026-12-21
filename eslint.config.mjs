import firebaseRulesPlugin from '@firebase/eslint-plugin-security-rules';

export default [
  {
    ignores: [
      'dist/**/*',
      'node_modules/**/*',
      'android-kiosk-launcher/**/*',
      'public/**/*',
      'scripts/**/*',
      'src/**/*',
    ],
  },
  firebaseRulesPlugin.configs['flat/recommended'],
];
