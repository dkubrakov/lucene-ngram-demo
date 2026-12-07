# lucene-ngram-demo

Нечёткий поиск по n-граммам на **Apache Lucene 10.6** с **in-memory** индексом,
**Spring Boot 4.2** (Spring Batch 6.1) и **Java 21**.

Индекс целиком живёт в heap (`ByteBuffersDirectory`), поэтому:
- старт приложения = полная переиндексация из CSV;
- `commit()` не используется, поиск видит новые документы через NRT-refresh;
- после рестарта индекс пуст — это ожидаемое поведение, а не баг.

## Стек

| Компонент | Версия |
|---|---|
| Java | 21 |
| Spring Boot | 4.2.0 |
| Spring Batch | 6.1.x (в составе Boot) |
| Apache Lucene | 10.6.0 |
| Gradle | 9.9.3 (wrapper) |

## Структура

```
src/main/java/com/example/lucenesearch
├── LuceneNgramDemoApplication.java
├── api/             DTO ответов (Hit, SearchResponse, ReindexResponse, IndexStatsResponse)
├── batch/           BatchConfig (CSV -> Lucene), IndexWarmupRunner (индексация при старте)
├── config/          LuceneConfig (Directory, Analyzer, IndexWriterConfig)
├── index/           NGramAnalyzer, NGramQueryBuilder, LuceneIndexService
├── model/           Item(id, data, description)
├── search/          SearchService (score, пороги, подсветка)
└── web/             SearchController
data/items.csv       демо-данные (id,data,description)
```

## Запуск

```bash
./gradlew bootRun
```

`gradle.properties` содержит `org.gradle.java.home`, потому что в PATH на этой машине
Java 8. Если JDK 21 переустановлен — поправьте путь или задайте `JAVA_HOME`.

При старте `IndexWarmupRunner` запускает batch-job и логирует:

```
In-memory Lucene index ready: 10 docs, 0 MB of index files
```

## API

Поиск:

```bash
curl "http://localhost:8080/api/search?q=lucen&limit=10&minRelativeScore=0.35"
```

| Параметр | По умолчанию | Смысл |
|---|---|---|
| `q` | — | поисковый текст (n-граммы 2..4) |
| `limit` | 20 | максимум результатов (жёстко ограничен `app.search.max-limit`) |
| `minScore` | 0 | абсолютный порог BM25 |
| `minRelativeScore` | 0.35 | доля от лучшего результата (`score / bestScore`) |

Переиндексация и статистика:

```bash
curl -X POST http://localhost:8080/api/admin/reindex
curl http://localhost:8080/api/admin/stats
```

`stats` отдаёт `documents`, `indexBytes` (размер файлов индекса) и `heapUsedBytes` —
по этим цифрам подбирается `-Xmx`.

Пример ответа:

```json
{
  "hits": [
    {
      "id": 1,
      "score": 8.42,
      "relativeScore": 1.0,
      "data": "Spring Boot and Apache Lucene",
      "description": "Full-text search with n-grams for fuzzy matching",
      "dataHighlights": ["<mark>Spring</mark> Boot and Apache <mark>Lucene</mark>"],
      "descriptionHighlights": ["Full-text search with n-grams for fuzzy matching"]
    }
  ],
  "totalHits": 3,
  "bestScore": 8.42,
  "tookMs": 6
}
```

## Конфигурация

```yaml
app:
  lucene:
    ram-buffer-mb: 64      # IndexWriter RAM buffer; сегменты и так в heap
    ngram: { min: 2, max: 4 }
  import:
    csv: ./data/items.csv
    on-startup: true       # false -> индекс не строится, /api/search пуст
  search:
    min-should-match: 0.4  # доля n-грамм запроса, обязанная совпасть
    max-limit: 100
```

Тюнинг:
- `ngram 2..4` — баланс recall/размер индекса. `3..3` — компактнее, но хуже частичные слова.
- `min-should-match 0.5–0.7` — точнее, `0.3–0.4` — нечётче.
- `-Xmx` — в `bootRun` стоит `1g`; для реальных объёмов смотрите `/api/admin/stats`.

## Как это работает

1. `NGramAnalyzer`: `StandardTokenizer` → `LowerCaseFilter` → `NGramTokenFilter(2,4)`.
   Offsets исходных слов сохраняются, поэтому highlighter подсвечивает слова целиком.
2. `NGramQueryBuilder`: те же n-граммы из запроса → `BooleanQuery` c `minimumShouldMatch`
   отдельно по `data` и `description` (буст 1.5).
3. `SearchService`: `search(query, n, sort, doDocScores=true)`, сортировка score desc + id asc,
   отсечение по `minScore`/`minRelativeScore`, `UnifiedHighlighter` с `<mark>`.
4. `LuceneIndexService`: `IndexWriter` + `SearcherManager`; `refresh()` = NRT, без `commit()`.

## Грабли, проверенные на этом проекте

- **`search(query, n, sort)` возвращает `score = NaN`.** В Lucene `doDocScores` по умолчанию
  `false`. Нужен перегруз `search(query, n, sort, true)`, иначе все относительные пороги ломаются.
- **`NGramTokenFilter` в Lucene 10**: конструктора `(stream, min, max)` нет — только
  `(stream, min, max, preserveOriginal)` или `(stream, gramSize)`.
- **Spring Batch 6.1**: `Job`/`Step` лежат в `org.springframework.batch.core.job` /
  `org.springframework.batch.core.step`, item-инфраструктура — в
  `org.springframework.batch.infrastructure.item`.
- **N-граммы не равны Levenshtein**: пропуск/лишний символ ловятся, перестановка (`spirng`)
  почти нет. Для настоящей типографической устойчивости нужно отдельное поле с
  `FuzzyQuery`/`lucene-suggest`.
- **HTML в подсветке**: `DefaultPassageFormatter(..., escape=true)` экранирует исходный текст,
  но `data`/`description` в ответе всё равно нужно экранировать на клиенте.
- **PowerShell 5.1**: `Invoke-RestMethod` декодирует JSON без `charset` как Latin-1, поэтому
  кириллица выглядит как `ÐŸÐ¾Ð¸ÑÐº`. Сам сервер отдаёт корректный UTF-8 (проверено чтением
  `RawContentStream` как UTF-8); используйте `curl.exe` или PowerShell 7.
- **Память**: `indexBytes` — это только файлы индекса; реальный heap выше в 1.5–2.5 раза.
  `Field.Store.YES` дублирует весь текст в heap (нужен для подсветки и ответа API).

## Если индекс не влезает в heap

Замените `ByteBuffersDirectory` на `MMapDirectory` в `LuceneConfig` — код сервиса менять
не нужно, `Directory` уже вынесен в бин. Тогда индекс переживёт рестарт (уберите
`app.import.on-startup` или оставьте его как проверку «пусто → залить»), а `commit()`
понадобится вернуть в writer.
