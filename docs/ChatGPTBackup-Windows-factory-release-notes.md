# ChatGPTBackup Windows x64 — unsigned portable factory

**Unsigned Windows executable.** Authenticode is NotSigned, so Windows may display a trust/SmartScreen warning. Download only from this repository and verify the SHA-256 checksum.

One standalone Windows x64 EXE, no companion files or separate app installer. Requires an already-installed Microsoft Edge WebView2 Runtime; the .NET runtime is embedded. No account or sign-in is needed.

Open a local ChatGPT export ZIP/JSON, search/view conversations, switch alternate branches, preview local image/text attachments, use Save As for local attachment bytes, and copy conversation text to the clipboard. The appearance preference is retained, but archives are intentionally session-only and must be reimported after closing, as in the original web app. There is no desktop SUR/native updater or external account/assistant integration in this factory. The app rejects external navigation/HTTP resources; the exact native qualification ran with outbound traffic firewall-blocked in a disposable Windows runner (system WebView2 runtime maintenance is outside the app's control).

Qualified exact bytes: 72,006,068 bytes, SHA-256 `4f9350906b38685e5a4faab52483b4115e82a711fdd7e18fa4040c65288e2ed1`. Actual native tests use only generated synthetic archives and attachments. No real chat or account data used.

- Source: `ff05320e823817c6dd9094910c7a08240cc7de63`
- [Windows factory native qualification](https://github.com/marcusdhaynes/ChatGPTBackup/actions/runs/51509162702)
- [Same exact EXE expanded ZIP and attachment qualification](https://github.com/marcusdhaynes/ChatGPTBackup/actions/runs/51510375460)

This distinct Windows factory offering does not replace the existing Android release, website or their update channels.
