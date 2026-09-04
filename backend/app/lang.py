"""Language resolution: ?lang= wins, Accept-Language header falls back."""

LANGS = ("en", "hi", "bn")


def resolve_lang(query_lang: str | None, accept_language: str | None) -> str:
    """Pick en|hi|bn. Query param (already pattern-validated) wins.

    Header parsing is lenient by design: first tag, base subtag only,
    anything else falls back to "en" (never 422 on headers).
    """
    if query_lang in LANGS:
        return query_lang
    if accept_language:
        code = accept_language.split(",")[0].strip().lower().split("-")[0]
        if code in LANGS:
            return code
    return "en"
