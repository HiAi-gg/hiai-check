# Security policy

## Report a vulnerability privately

Email [support@hiai.gg](mailto:support@hiai.gg) with the subject **HiAi-Check security report**. Please keep sensitive reports out of public issues, discussions and pull requests.

Include the client, version or commit, operating system, expected behavior, observed impact and minimal steps to reproduce with synthetic media. If an archive triggers the issue, first describe its structure. Ask how to share sensitive details before sending files.

Remove tokens, signing material, private notes, original media, location metadata and personal paths from logs and screenshots. If a credential was exposed, revoke it at its provider.

## Versions

Report issues against the latest [GitHub release](https://github.com/HiAi-gg/hiai-check/releases/latest). The portable web, CLI and local agent tools share one version. Native Android has its own version listed in the same release. The legacy WebView shell is provided for migration and has no separate patch stream.

## Safe use

- Verify the checksums and Android signing certificate in the [release guide](RELEASE.md). Back up originals before upgrading.
- Keep the local API and agent tools restricted to trusted callers. Use read-only access where possible. Review the destination, file order and contents before confirming a transfer.
- Treat imported archives and media as untrusted. Keep the operating system, browser and local media tools updated.
- Exported originals can retain camera and location metadata. Inspect the package before sharing it.
