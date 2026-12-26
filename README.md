# Quick Invoice

An Android app that fills in and shares PDF invoices in a few taps.

- **Invoice**: the next number, today's date, end-of-month due date and work month are filled in for you. The PDF opens in your PDF app and isn't kept.
- **Tax** (turn it on in Config): enter when a payment arrived and the invoice date, number and service period follow. Each PDF is saved to Documents or a folder you choose, the form moves to the next month, and a batch can be shared in one go.
- **Config**: your own information (as many sets as you need) and clients, saved once and picked per invoice, plus settings.
- **Backup**: automatic to a file you pick (Google Drive works), or through the share menu.

Every field can be edited. Your data stays on your phone and in the backups you set up.

## Install

Add this repository's URL to [Obtainium](https://github.com/ImranR98/Obtainium), or download the APK from Releases. Needs Android 10 or later.

## Release a new version

Raise `VERSION_NAME` and `VERSION_CODE` in `gradle.properties` and push to `main`. GitHub Actions builds, signs and publishes it. The signing key is read from the `SIGNING_KEY` repository secret, as `password:base64-of-the-PKCS12-keystore`.

## Credits

PDFs use the [Lato](https://www.latofonts.com) typeface under the [SIL Open Font License](licenses/Lato-OFL.txt). Icons are Google's [Material Symbols](https://fonts.google.com/icons), under the Apache License 2.0.
