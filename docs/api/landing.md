# Landing page API — `/api/landing/v1`

`szammam.pl`: customer sign-up and sign-in, the "for partners" link, and the page that e-mail links open. Conventions, tokens, error codes and shared types: [README.md](README.md).

Partners never sign in here: the panel is on `partners.szammam.pl`.

| Method | Path | Auth | Success | Purpose |
|---|---|---|---|---|
| POST | `/auth/otp/request` | – | 202 | Send a sign-in code by SMS |
| POST | `/auth/otp/verify` | – | 200 | Sign in or sign up; sets the refresh cookie |
| POST | `/auth/refresh` | cookie + `X-Requested-With` | 200 | New access token; replaces the cookie |
| POST | `/auth/logout` | cookie + `X-Requested-With` | 204 | End the session; clears the cookie |
| GET | `/me` | Bearer | 200 | Own account (`CustomerUser`) |
| GET | `/partners` | – | 302 | Redirect to `https://partners.szammam.pl` |
| POST | `/profile-changes/confirm` | – | 200 | Confirm an e-mail link (see below) |

## Types

```ts
export interface WebTokenResponse {
  accessToken: string;          // keep in memory only, not in localStorage
  tokenType: 'Bearer';
  expiresIn: number;            // seconds (900)
  newUser: boolean;             // true when this sign-in created the account
}
```

There is no `refreshToken` in the body: it is in the httpOnly `szammam_refresh` cookie (7 days, path `/api/landing/v1/auth`).

## Sign-up and sign-in

Same steps as the mobile app ([mobile.md](mobile.md#sign-in-and-sign-up)), with `credentials: 'include'` so the browser stores the cookie:

```ts
const res = await fetch('/api/landing/v1/auth/otp/verify', {
  method: 'POST',
  credentials: 'include',
  headers: { 'Content-Type': 'application/json' },
  body: JSON.stringify({ phoneNumber, code, fullName }),
});
```

The account is the same one the mobile app uses. On page load, call `POST /auth/refresh` (with `credentials: 'include'` and `X-Requested-With`) to find out whether the user is still signed in: `200` gives an access token, `401` means signed out.

## "For partners" link

Link to `/api/landing/v1/partners`, or straight to `https://partners.szammam.pl`. The endpoint answers `302` with the panel's address, so the target can change without a new landing release.

## Confirm an e-mail link

E-mails that confirm a customer's new address link to `https://szammam.pl/confirm-change?token=<token>`. That page reads `token` from the URL and posts it:

`POST /profile-changes/confirm` `{ "token": "<token>" }` → `200 PendingChange` with `status: "CONFIRMED"`. No sign-in is needed: the link is the proof.

| Answer | Show |
|---|---|
| `200` | "Your e-mail address is changed" |
| `400 invalid_confirmation_token` | "This link is invalid, expired or already used" |
| `409 email_taken` | "This address is already used by another account" |

Remove the token from the address bar after reading it (`history.replaceState`), so it does not end up in the browser history or a `Referer` header.
