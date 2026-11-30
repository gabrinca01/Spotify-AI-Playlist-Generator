# 10 — Structured outputs and versioned prompts

**Prerequisites:** [00-GLOSSARY.md](00-GLOSSARY.md), ADR-002.

---

## What “structured output” means

Instead of the model answering:

> “Sure! I’d pick Bohemian Rhapsody and maybe some Tears for Fears…”

we require JSON that maps to a Java type, e.g.:

```json
{
  "selectedTrackIds": ["spotify:track:…", "spotify:track:…"]
}
```

or a full `PlaylistIntent` object for extraction.

**Parsing English with regex is rejected** — brittle and untestable.

Spring AI / provider “response format” features help enforce JSON. Mapping stays in infrastructure (`StructuredOutputMapper`); application sees domain/DTO types only.

---

## What is a prompt template?

A text file with placeholders:

```text
User request:
{{prompt}}

Requested track count: {{requestedTrackCount}}
…
```

Stored under `src/main/resources/prompts/`:

| File | Purpose |
|------|---------|
| `intent-extraction-v1.txt` | Prompt → PlaylistIntent |
| `tool-planning-v1.txt` | Guide tool use |
| `candidate-selection-v1.txt` | Rank candidates |

`PromptTemplateProvider` loads and renders them.

---

## Why version in the filename (`v1`)?

- **Never edit `v1` in place** after it ships — add `v2` instead  
- Config `app.ai.prompt-version` selects which family to use  
- Auditing / debugging: “this playlist was generated with intent prompt v1”  

Changing a prompt changes model behavior; versioning makes that change visible.

---

## Prompt vs Java (again)

The selection prompt says “choose ONLY candidate ids.” That reduces mistakes.

`CandidateSelectionValidator` still enforces the rule. Prompt ≠ security control.

---

## What we rejected

| Idea | Why |
|------|-----|
| Free-form text forever | Unpredictable, hard to test (ADR-002) |
| Prompts embedded as huge Java strings only | Harder to review/diff; we use classpath resources |
| Application layer depending on Spring AI schema APIs | Breaks hexagonal isolation |

---

## Interview answer

> “We use versioned classpath prompts and structured JSON mapped into Java records. That gives type safety and contract tests without live API calls. Prompt changes are additive versions. Business invariants stay in Java validators.”

---

## Where to look

- `src/main/resources/prompts/`
- `infrastructure/adapter/ai/PromptTemplateProvider.java`
- `infrastructure/adapter/ai/StructuredOutputMapper.java`
- `PromptTemplateProviderTest`, `StructuredOutputMapperTest`
