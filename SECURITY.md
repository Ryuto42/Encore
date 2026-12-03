# Security Policy

## Reporting a vulnerability

Please do not open a public issue. Report vulnerabilities through GitHub's [private vulnerability reporting](https://github.com/Ryuto42/Encore/security/advisories/new). I will confirm the report and follow up until a fix is merged.

## Supported versions

Encore is built from source. Only the latest commit on `main` is supported.

## Areas of interest

- **Imported files**: Spotify history ZIPs and folders, and backup ZIPs from other devices
- **Credentials**: how the Spotify Client Secret and access tokens are stored and sent
- **Network**: requests to Spotify, iTunes and Deezer, and the images loaded from them
- **Sharing and intents**: shared images through `FileProvider` and links opened in Spotify

## Safeguards

- **No server**: history and results stay on the device. There is no analytics or usage reporting.
- **Encrypted secrets**: the Client Secret is encrypted with a key in the Android Keystore, and it is excluded from auto backup and backup ZIPs along with access tokens.
- **HTTPS only**: cleartext traffic is not allowed.
- **Untrusted input**: backup and history ZIPs are validated while they are read, and IDs are checked before they are used in requests or links.
