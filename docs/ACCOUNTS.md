# SlideExtract 0.6.0-p6 · build 16 · Assisted

Models → Online opens the credential manager. Use the ChatGPT plan button for eligible accounts, Connect OpenRouter to obtain a user-controlled key, or add named API keys for OpenRouter, Gemini or OpenAI. Keep key labels non-sensitive. OpenRouter account linking creates a key that may spend your credits. Remove it on the provider site to revoke. Local removal deletes its stored copy. No embedded developer credentials or automatic fallback across accounts.

The initial project page offers Extract without rewriting and Extract + rewrite. Select Local Qwen, Online or Hybrid, language, account and model. The same wizard works after extraction via Rewrite lecture. Choosing ChatGPT requests its model catalog. Confirm once for the entire project. Cloud processing sends extracted text and transcript, including repeated occurrences, to the chosen provider. It does not attach media. Long inputs split into multiple requests. Hybrid sends text with low OCR confidence, explicit warnings or detected source conflicts and uses an installed Qwen pack for other pending slides. Heuristics can misclassify. Normal exports and PDF + AI drafts use existing review and source checks. Review drafts before relying on them.

The service checkpoints each completed slide. On failure, run Rewrite lecture again with the same account or choose another explicitly. Completed current drafts and approved work are skipped. A partial slide can incur another charge. No automatic replay after process death. No automatic switch from a plan to API billing. This is separate from the p5 single-slide assistant, whose temporary key is not stored.

The assisted build stores named credentials in app-private no-backup storage encrypted with AES-GCM using an Android Keystore key. Service intents carry identifiers, not credentials. The local browser callback uses a short-lived loopback listener with a random port, state and S256 PKCE. ChatGPT uses an installation UUID, dynamic registration, signed ID-token validation, scoped access, serialized refresh and the streaming Responses endpoint. Signing out attempts remote revocation and clears the local connection. Manage plan use at https://chatgpt.com/settings/usage. Browser return requires keeping the app process alive. Reopen SlideExtract manually if the browser stays visible.

Official contracts
- https://developers.openai.com/siwc/token-sharing-open-source
- https://openrouter.ai/docs/guides/overview/auth/oauth
- https://ai.google.dev/gemini-api/docs/api-key

Experimental integration. Unit fixtures exercise PKCE, signed identity claims, scope checks, catalog parsing, completed streams and interruption. Before production rollout validate real browser round trips, Keystore persistence across restart, revocation and account quotas on target hardware. Use synthetic text for the first test.
