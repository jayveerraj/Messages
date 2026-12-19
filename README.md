# Messages

A simple, private SMS and MMS app for Android that **warns you about scam messages**. Every
message you receive and every link in it is checked on the phone, without opening the link, and
risky ones are shown with a red border and an explanation of what's wrong.

Everything stays on the phone: no internet permission, no account, no analytics.

## Features

### Scam warnings

When a message arrives, Messages checks it before it shows the notification:

- **Its links**, without opening them. A link is risky when it:
  - downloads an Android app (`.apk`), the usual way scams take over a phone;
  - uses a brand's name but isn't the brand's website (`sbi-kyc-update.xyz`, `hdfcb4nk.com`),
    including letters from other alphabets or digits that look like letters;
  - hides where it goes: a link shortener (`bit.ly`), a bare number (`http://103.24.8.9/`) or
    text before an `@` (`https://sbi.co.in@evil.xyz` really opens `evil.xyz`);
  - ends in a cheap ending scams favor (`.xyz`, `.top`, `.click`...), contains bait words
    (`kyc`, `reward`, `verify`) or sits on a free website service anyone can use;
  - opens a WhatsApp or Telegram chat with a stranger, or starts a UPI payment;
  - is on a scam website list you subscribed to in [SpamWall](https://github.com/jayveerraj/SpamWall).
- **Its words**: threats to block an account or SIM, update KYC/PAN/Aadhaar, cut the electricity
  tonight, a parcel on hold, prizes, part-time jobs, guaranteed returns, instant loans, refunds,
  "digital arrest", "enter your UPI PIN to receive", "share the OTP", screen-sharing apps like
  AnyDesk, and pressure like "urgent" or "within 24 hours". In English, Hinglish, Hindi and
  Gujarati.
- **Its sender**: an ordinary mobile number, a number from another country, or a registered
  Indian business (`AD-HDFCBK-S`). A message about SBI with a link that doesn't go to SBI is
  flagged when it comes from a mobile number.

Risky messages get a **red border** (likely scam) or an **amber one** (be careful), with the
reasons right under them and in the notification. Tapping a link always shows where it really
goes first, with *Copy link* and *Check on VirusTotal*; a risky one needs *Open anyway* and a
confirmation. Links to a bank's or service's official website say so.

A registered business sender can't be faked on Indian networks, so its usual wording ("KYC due",
"reward points") and short links don't raise warnings; its links still do when they pretend to be
another brand or download an app. Messages from your contacts only get warnings for dangerous
links and for wording no honest sender uses. A site you know is fine can be trusted with one tap
(*Settings → Trusted websites*).

Why the link is never opened to check it: scam links usually carry a code unique to each
recipient, so opening one tells the scammer your number is real; and scam pages show harmless
content to anything that doesn't look like a person. The check is a warning, not a guarantee:
it can't catch every scam, and now and then it will flag an honest message.

### Reporting

*Report* on a message opens the places to report it in India: **Sanchar Saathi (Chakshu)** for
fraud, an SMS to **TRAI's 1909** with the message, sender and date filled in for unwanted
commercial messages, the **cyber fraud helpline 1930** (call at once if you lost money) and
**cybercrime.gov.in**. Block the sender or delete the message from the same place.

### Messages

- **SMS and MMS**: pictures, videos and files, group messages (as one MMS everyone sees, or as
  separate SMS), dual SIM with a SIM choice per message, delivery reports, failed messages to
  retry.
- **Conversation list** with tabs for *Personal*, *Banks & services* and *Offers*: promotional
  senders (names ending in `-P`) stay in *Offers* instead of filling *All*.
- **One-time codes**: *Copy* on the notification and the message, hidden on the lock screen, and
  optionally deleted a day after they arrive.
- **Notifications** with *Reply*, *Mark as read* and *Copy code*.
- **Pin, archive, mute**, mark as unread, search conversations and message text.
- **Send later**: long-press *Send* for in 1 hour, tomorrow at 9:00 or a date and time.
- **Read aloud** any message, and **large text** for reading without glasses.
- **Recycle bin**: deleted text messages stay 30 days.
- **Blocked messages**: messages from blocked senders or with blocked words aren't notified but
  kept for 30 days, so a message blocked by mistake can be read and put back.
- **Backup**: the text of all SMS to a JSON file you choose, and back.
- Quick replies from any dialer's incoming call screen ("Respond via message"), and sharing text
  and pictures from other apps.

### With SpamWall

[SpamWall](https://github.com/jayveerraj/SpamWall) is optional. Connected (*Settings →
SpamWall*):

- its rules (numbers, series, sender names like `sender:??-HDFCBK*`) block or silence messages;
  silenced ones arrive without sound;
- blocking a sender in Messages adds a SpamWall rule too;
- its **scam website lists** (phishing and malware sites, refreshed daily) are checked for every
  link, on the phone. SpamWall only learns the host names of the links, never the messages.

Without SpamWall, Messages blocks with Android's own blocked numbers.

## Permissions

| Permission | Used for |
|---|---|
| SMS, MMS | Receiving, sending and storing messages (given by Android to the default SMS app) |
| Contacts | Names and photos, choosing recipients, and fewer warnings for people you know |
| Phone | The SIMs to send from, and the phone's own number in group messages |
| Notifications | New messages |
| Run at startup | Arming scheduled messages again after a restart |

Messages has no internet permission. MMS go through Android's own MMS service.

## Building

Requires JDK 17+, the Android SDK (compileSdk 37) and a checkout of
[SpamWall](https://github.com/jayveerraj/SpamWall) next to this one: Messages builds SpamWall's
client library from it.

```sh
git clone https://github.com/jayveerraj/SpamWall.git
git clone https://github.com/jayveerraj/Messages.git
cd Messages
./gradlew :linkcheck:test :app:testDebugUnitTest :app:assembleDebug
```

Use `-PspamwallDir=<path>` if SpamWall is somewhere else. The scam checks are in the `linkcheck`
module, plain Kotlin without Android, with their tests. Release builds on GitHub Actions are
signed when the `MESSAGES_KEYSTORE_BASE64`, `MESSAGES_KEYSTORE_PASSWORD` and
`MESSAGES_KEY_ALIAS` secrets are set.

## Releases

Download the newest signed APK: [Messages.apk](https://github.com/jayveerraj/Messages/releases/latest/download/Messages.apk).
Every signed build on `main` replaces the APK in the `latest-build` release.

After installing, open Messages and tap *Set as default* so Android delivers your messages to it.

## Credits

- [Fossify Messages](https://github.com/FossifyOrg/Messages) (GPL-3.0), whose handling of the SMS
  and MMS store, the sent and delivered reports and the default SMS app's required parts showed
  the way. Messages is written in Compose and doesn't contain Fossify's code; its license, the
  GPL-3.0, is also Messages'.
- MMS are read and written following the OMA MMS Encapsulation and WAP WSP specifications.
- Icons from [Material Design icons](https://github.com/google/material-design-icons) by Google
  (Apache 2.0).

## License

[GPL-3.0](LICENSE)
