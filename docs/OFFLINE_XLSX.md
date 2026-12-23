# Offline Excel generation

MobileBot11 can create a basic `.xlsx` workbook locally on Android without a network connection.

## Request format

The task must explicitly request Excel, XLSX, or an electronic spreadsheet. The first non-empty line becomes the workbook title.

For a structured table, put column names on the next line and separate cells with semicolons, tabs, or vertical bars:

    План закупок
    Наименование;Количество;Цена
    Болты;10;25
    Гайки;20;15

For a simple list, put one item per line. MobileBot11 creates numbered columns `№` and `Пункт`.

## Output

- Saved through Android MediaStore to `Downloads/MobileBot11`.
- Uses the Office Open XML workbook format with inline strings.
- Text is escaped as XML and formula-like values remain text; the generator does not evaluate formulas.
- The generated sheet has a title row, a header row, and an auto-filter over the data table.

## Safety limits

- Up to 500 data rows.
- Up to 20 columns.
- Up to 32,767 characters per cell.
- Up to 100,000 characters total.
- No external links, macros, formulas, scripts, or imported workbook templates are executed.

The current implementation is a deterministic offline table writer, not a full spreadsheet editor. Numeric cells are stored as text; formatting, formulas, multiple sheets, charts, and CSV quoting are not yet supported.
