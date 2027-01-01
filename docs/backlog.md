# Backlog

Work the owner asked for but not yet to be started. Take an item off when it ships.

## Windows and Linux

- Subscriptions are missing there, with their Renewals card on Today (`TodayBoard.renewals` is there already). When they are built: the currency
  waits for the first full sync (`SubCenter.pickCurrency`), and Undo of a renewal is `restoreRenewed`.
- The installers aren't code-signed, so SmartScreen warns on Windows. It takes a certificate in the owner's name: Azure Trusted Signing (a monthly
  fee, identity check) or an OV certificate (a yearly fee, key on a token or in a cloud HSM), then one `signtool` step in `desktop-build.yml`.
