/** Errors of the mail server in plain words; others keep their technical name, which helps with the search. */
const KNOWN: Readonly<Record<string, string>> = {
  AddressRefused: 'address',
  ConnectException: 'unreachable',
  MailConnectException: 'unreachable',
  SocketConnectException: 'unreachable',
  SocketTimeoutException: 'unreachable',
  UnknownHostException: 'unreachable',
  AuthenticationFailedException: 'login',
};

/** The translation key of an email's last error and its parameter (requirement 209). */
export function emailError(error: string): { key: string; params: { name: string } } {
  return { key: `letters.errors.${KNOWN[error] ?? 'other'}`, params: { name: error } };
}
