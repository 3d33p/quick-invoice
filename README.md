# Quick Invoice

An Android app that makes PDF invoices in a few taps. Free and open source.

<p align="center">
  <img src="docs/screenshots/invoice.png" height="380" alt="Invoice tab with the number, dates and work filled in">
  <img src="docs/screenshots/parties.png" height="380" alt="Picking the client, your own information and the terms">
  <img src="docs/screenshots/settings.png" height="380" alt="Settings with saved information, clients and PDF options">
  <img src="docs/screenshots/pdf.png" height="380" alt="The finished PDF invoice">
</p>

<p align="center"><sub>All names, addresses and amounts shown are made up.</sub></p>

## Features

- **Invoice**: the next number, today's date, end-of-month due date and work month are filled in for you. The PDF opens in your PDF app, or goes straight to the share menu, and isn't kept.
- **Tax** (hidden by default): enter when a payment arrived and the invoice date, number and service period follow. Each PDF is saved to Documents or a folder you choose, the form moves to the next month, and a batch can be shared in one go.
- **Settings**: your own information (as many sets as you need) and clients, saved once and picked per invoice, plus an optional biometric lock and your own PDF names.
- **Reminder** (off by default): a notification to send invoices, 2 days before each month ends, around the time you choose. It uses no background service.
- **Backup**: automatic to a file you pick (Google Drive works), or through the share menu.

Every field can be edited.

## Privacy

Quick Invoice has no internet permission, so it can't send your data anywhere. Everything stays on your phone, in the PDFs you share, and in backups: the ones you set up here, and Android's own app backup if you use it. The links in Settings simply open in your browser.

## Install

Add this repository's URL to [Obtainium](https://github.com/ImranR98/Obtainium), or download the APK from Releases. Needs Android 10 or later.

## Release a new version

Raise `VERSION_NAME` and `VERSION_CODE` in `gradle.properties` and push to `main`. GitHub Actions builds, signs and publishes it. The signing key is read from the `SIGNING_KEY` repository secret, as `password:base64-of-the-PKCS12-keystore`.

## License

Quick Invoice is licensed under the [GNU General Public License v3.0](LICENSE). You can use, change and share it, but if you distribute the app or a modified version, you must make its source code available under the same license.

The font and icons below keep their own licenses.

## Credits

PDFs use the [Lato](https://www.latofonts.com) typeface under the [SIL Open Font License](licenses/Lato-OFL.txt). Icons are Google's [Material Symbols](https://fonts.google.com/icons), under the Apache License 2.0.
