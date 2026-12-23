# Offline PDF generation

MobileBot11 can create a text-only PDF locally on Android 10+ without a network connection or third-party document service.

## Request format

Ask explicitly to create a PDF. The first non-empty line becomes the title when the request contains multiple lines. Remaining lines become paragraphs. Lines beginning with `-` or `•` are rendered as bullets. For a one-line request, the text is kept as the body under the default title.

Example:

    Создай PDF
    План работ на неделю
    Подготовить материалы
    - Проверить оборудование
    - Составить отчёт

## Output and layout

- Saved to `Downloads/MobileBot11` through Android MediaStore.
- Uses Android's native `PdfDocument` renderer and system sans-serif font, including Cyrillic glyphs.
- A4-like page size (595 × 842 points), automatic text wrapping and pagination.
- The app writes a pending MediaStore item first and deletes it if writing fails.

## Limits

- Up to 300 paragraphs.
- Up to 40,000 input characters.
- Up to 2,000 rendered lines and 50 pages.
- Text-only output; no images, tables, links, or rich typography.
- The renderer does not interpret HTML, Markdown, scripts, or external content.
