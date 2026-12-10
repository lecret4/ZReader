<div align="center">

# ZReader

**English** | [简体中文](./README.zh-CN.md)

</div>

ZReader is an unofficial third-party Android reader app for Archive of Our Own (AO3). It started as a personal project for my own use, and as it matured, I decided to share it.

It is completely free and ad-free, allowing you to search and download AO3 works, with support for **Kudos**, **Comments**, **Account Login**, **Translation**, and more.

> [!WARNING]
> - This app is an unofficial third-party client and is not affiliated with, authorized, or endorsed by Archive of Our Own (AO3);
> - The built-in Bing Translate and Google Translate options use unofficial, non-official endpoints without provider authorization, so they may be subject to rate limiting (HTTP 429) or other risks;
> - ZReader has no backend server of its own—it does not store or distribute any works, nor does it upload your data. It is essentially a combination of a **browser + local reader**.

---

## Download

You can download the Android APK here: [ZReader-1.1.0-release.apk](https://github.com/lecret4/ZReader/releases)

---

## Features

### Search

Supports 22 **Include** filters and 11 **Exclude** filters, including but not limited to: Characters, Relationships, Fandoms, and more.

You can combine these filters freely to get precise search results.

The filter panel layout is customizable—you can collapse or hide filters you rarely use, drag to reorder sections, or pin frequently used quick-filter presets.

Your recent search filters are automatically saved in local history, and you can favorite them for quick re-searching. This is a convenience feature and can be disabled.

---

### Browse

The work browsing list uses an AO3-inspired card layout.

Supports fullscreen browsing, importing custom fonts and background images, and adjusting the UI color scheme.

Work metadata can be translated on the fly, with deeply integrated translation for an immersive browsing experience.

Tags, series, and author names are all clickable, and you can customize their tap actions.

---

### Reading

You can download works directly to your bookshelf while browsing, or import local AO3 work files (currently HTML format only).

> The parser handles standard works well, but works containing **complex CSS styles or images** are not yet supported and may not render properly. Support for these is planned for future updates.

#### Customizing the UI

- **Typography**: Font size, letter spacing, line spacing, paragraph spacing, translation spacing, horizontal screen margins, and first-line indentation
- **Themes**: Fullscreen reading, importing custom fonts and background images, and adjusting the UI color scheme
- **Translation**: Choose independently which parts of a work to translate and toggle bilingual display—for example, you can choose not to translate chapter titles and comments

#### Kudos & Comments

> ZReader links a file to an AO3 work by reading the **source statement / original work URL** at the beginning of the file.
>
> Therefore, whether a work is imported locally or downloaded via search, there is no difference in functionality—every feature is available, including **Kudos** and **Comments**.

At the end of each chapter, you can leave **Kudos**, view chapter comments, or post a comment.

Tapping to read comments displays the first few comments for the chapter inline; if more comments exist, you can tap to expand and view them.

Tapping to leave a comment opens a built-in WebView that takes you directly to the comment section of the work on AO3, so you can post your comment and return to reading.

> [!TIP]
> Many works allow guests to leave kudos and comments, so even if you are not logged in, you can still use these features whenever the work permits.
>
> The app also supports account login—once signed in, you can search login-restricted works and leave kudos and comments without guest restrictions.

#### Later Kudos

If you only want to read offline for now, or if AO3 is undergoing maintenance, **Later Kudos** can help!

You can give Kudos to a work at any time, even without an internet connection. Failed kudos requests are automatically moved to **Later Kudos**, and once you are back online, you can send all queued kudos with a single tap.

> [!NOTE]
> To avoid putting load on AO3's servers, after you tap to send all, queued kudos requests are sent automatically in the background at a default interval of one every 60 seconds;
>
> You can adjust this interval in Settings (minimum 30 seconds, no maximum limit);
>
> All of these kudos were **manually given** by you—the app provides no automated bulk kudos, download, or commenting features.

---

### Translation

Supports three optional translation engines: **Remote Machine Translation**, **AI Translation**, and **On-Device Model Translation**.

#### 1. Remote Machine Translation

Provides **unofficial endpoints** for **Google Translate (Google GTX)** and **Bing Translate (Bing Web)**. They work out of the box with no configuration required.

> [!WARNING]
> Google Translate (Google GTX) appears to be traditional neural machine translation without any generative LLM mixed in.
>
> However, Bing Translate (Bing Web) responses include `"usedLLM": true`, which may indicate that generative AI is used to assist with translation.

#### 2. AI Translation

Supports any model service compatible with the OpenAI `/v1/chat/completions` specification. Simply enter your Base URL, API Key, and model name to get started—ideal for scenarios requiring higher translation quality and contextual coherence.

> [!WARNING]
> Please respect creators and **never** use this service on works whose authors state that "AI translation" or similar usage is prohibited.
>
> Even if the author has not stated this, please check your AI provider's terms of service beforehand to confirm that their agreement explicitly states your usage data will not be used for LLM training.

When using AI Translation, three translation quality tiers are available, differing mainly in how much extra context is attached:

- **[Low]** Attaches no context and sends only the current text to translate, minimizing token usage
- **[Medium]** Includes a few preceding and following paragraphs as context so the AI knows what has just happened, improving translation quality and avoiding disjointed phrasing
- **[High]** Includes nearly full context; if the AI model is weak, this may backfire. Token cost relies heavily on prompt-cache hit discounts, so choose carefully

> [!TIP]
> - To reduce the number of requests, multiple text segments are merged into a single batch when translating. The batch limit can be modified in Settings;
> - If you use a pay-per-request API, you can raise this value to save costs, though the AI output may become more error-prone and fail translation checks;
> - Failed translations automatically fall back and retry, so if you notice your costs actually increasing, please lower this value;
> - You can also enable error logging under **Profile → Top-right menu → Error Logs** to observe whether translation errors occur frequently.

Prompts can be modified freely to suit your preferences:

- **Append for Batch Translation** and **Append for Style Retention** are appended to the end of your regular prompt only when their respective conditions are met;
- **Append for Style Retention** is written into the prompt only when you have enabled style retention and the source text in the current request actually contains relevant styles;
- Some styles can be handled locally, so even if the source text contains styles, this prompt is not necessarily included.

#### 3. Offline Translation

Uses Google ML Kit on-device translation models. An internet connection is required only the first time you enable a language to download the offline language pack; afterward, you can translate directly offline with zero data uploaded, ensuring privacy and fast responses.

> [!NOTE]
> The on-device models use lightweight traditional machine translation (non-generative AI). They are suitable for quick browsing and offline reading, though translation quality is not their strong suit.

---

### Glossary

Allows you to add glossary terms so translation results better match your preferences:
- For **Machine Translation**, this is implemented through placeholders or direct replacement, which may reduce translation quality.
- For **AI Translation**, glossary entries are automatically injected into the prompt to instruct the AI on how to translate these terms, better preserving quality.

> [!TIP]
> You can also quickly add glossary terms while reading: long-press to select a word, then tap anywhere else on the screen.
>
> A quick-add glossary popup will appear automatically, allowing you to enter the translation and save it.
>
> Afterward, all paragraphs on screen containing this word will be automatically re-translated.

---

### Known Issues

- English UI layout adaptation is not yet complete; some words may overflow or be truncated due to text width constraints
- Some UI text descriptions may be inaccurate or phrased awkwardly

---

## License

This project is open-sourced under the MPL-2.0 License.
