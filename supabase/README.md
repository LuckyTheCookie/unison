# Supabase (Unison accounts)

Project `oyoweptpwkgniigkcdbh` (Unison, region eu-west-3 / Paris).

## Migrations

```sh
supabase link --project-ref oyoweptpwkgniigkcdbh
supabase migration new <name>      # never hand-name the file
supabase db push                   # applies the migrations not yet recorded on the project
supabase migration list            # local vs remote
```

`20261211000000_accounts_sync.sql` was first run by hand in the SQL editor, so it has to be marked as applied once
before the first `db push`: `supabase migration repair --status applied 20261211000000`.

Every table in `public` has RLS with an owner-only policy. Helper tables and `security definer` functions that the
API must not reach live in the `private` schema.

`supabase/tests/run.sh` replays every migration on a throwaway Postgres in Docker and checks who can read what. Run it
after any change to the friends tables.

## Friends

Two phones that touch agree on a random code over Bluetooth. Each account sends it to `friend_join(code)` when its owner
taps "Add"; the friendship is created once two different accounts have sent the same code, within 7 days. The function
returns null while the other account is awaited, then the friend's id.

| What | Who reads it | Who writes it |
| --- | --- | --- |
| `friend_cards`: name, colour, summary of tastes (40 kB at most) | the owner and their friends | the owner |
| `friendships` | the two friends | `friend_join` only; either friend can delete it |
| `common_favorites(friend)` | the two friends, while both share their tastes | |
| `private.friend_pairs`: digests of codes | nobody | `friend_join` |

`friend_cards.previous` is the taste as it stood before the last day it changed. The day a card is created, it is that
day's first version, so a reaction does not reshuffle the mix being played. On day D (UTC), a phone uses `previous`
when `day = D` and it is not null, `taste` otherwise: both friends then compose the same mix without storing it.
`common_favorites` returns an intersection, so someone who adds a track to their favorites can learn whether a friend has
it too. Setting `taste` to null (sharing off) erases both versions.

## Auth settings (dashboard / Management API, not in a `config.toml`)

There is deliberately no `config.toml`: `supabase config push` would reset every setting it does not list.

| Setting | Value |
| --- | --- |
| Site URL | `https://unison.lthb.fr` |
| Redirect URLs | `https://unison.lthb.fr/auth/**` |
| Email confirmation | on |
| SMTP | `mail.lthb.fr:465`, user and sender `unison@lthb.fr`, name "Unison" (password only in the dashboard) |
| Email rate limit | 60 / hour |
| Templates | "Confirm signup" and "Reset password", French then English, source in `supabase/templates/` (paste into the dashboard or send through the Management API). The live ones are the designed versions (`confirm-signup.html`, `recovery.html`); a minimal text-and-link variant is kept as `*.plain.html`. Subjects: `Confirme ton compte Unison - Confirm your Unison account` and `Nouveau mot de passe Unison - New Unison password`. Links stay on our own domain: `{{ .SiteURL }}/auth/confirm/?token_hash={{ .TokenHash }}&type=signup` and `{{ .SiteURL }}/auth/reset/?token_hash={{ .TokenHash }}&type=recovery`; the page exchanges the token with `POST /auth/v1/verify`. Deploy the site **before** switching the templates. |

Confirmation links land on `https://unison.lthb.fr/auth/confirm/` (the `site/` directory of this repository), which hands
the session to the Android app. The privacy policy the app links to is `https://unison.lthb.fr/confidentialite/`.
