# wonderland-rag-java

A chatbot that answers questions about your own documents, with an evaluation lab that measures how good
the answers are. Built step by step with **Java 25** and **Spring AI 2.1**. The example document is
*Alice's Adventures in Wonderland*.

For every message, the chatbot

1. turns the message and the history into a question that makes sense on its own,
2. optionally lets a small LLM write a hypothetical answer to search with (HyDE),
3. finds candidates in the vector index,
4. lets a cross-encoder pick the best of them,
5. has the LLM answer from these passages only, and
6. remembers the conversation and condenses its older part when it gets too long.

The embedding model and the reranker run on your computer. Only the LLM is a service, [Groq](https://groq.com),
and it gets your questions and the passages that were found. It can be replaced by a local model, see below.

## Start

You need a JDK, version 25 or newer, and a [free API key](https://console.groq.com/keys) from Groq.

```
cp .env.example .env      # then put your key into .env
./wonderland
```

The first start downloads Maven, the libraries and two small models (about 225 MB) and builds the index. The library
that runs the models also puts about 200 MB of its own files into `~/.djl.ai`.

If Maven says `release version 25 not supported`, it has found an older Java. Point `JAVA_HOME` to a newer one,
for example with Homebrew on a Mac:

```
export JAVA_HOME="$(brew --prefix openjdk)/libexec/openjdk.jdk/Contents/Home"
```

### Without a key: a local model

With [Ollama](https://ollama.com) and about 16 GB of free memory, everything stays on your computer:

```
ollama pull gpt-oss:20b
export SPRING_PROFILES_ACTIVE=ollama
./wonderland
```

## Commands

| Command | What it does |
|---|---|
| `./wonderland` | Starts the chat; `exit` ends it |
| `./wonderland evaluate baseline` | Runs one stage of the evaluation: `baseline`, `chunking`, `reranker` or `hyde` |
| `./wonderland results baseline` | Shows the newest summary of a stage again |
| `./wonderland part3` | Starts the project as it was after Part 3 of the course (`part1` to `part6`) |
| `./mvnw test` | Runs the unit tests, without a key and without a network |

`wonderland` is a shell script. On Windows, call Maven directly (not tested yet):

```
mvnw.cmd -q spring-boot:run
mvnw.cmd -q spring-boot:run "-Dspring-boot.run.arguments=evaluate baseline"
```

The evaluation starts with one question. Set `question-limit: 6` in `evaluation.yml` for all of them. Groq's free
plan allowed 100 requests per day and model in December 2026, and all four stages together need about 250 for the
judge. When the daily limit is reached, the run stops, and the same command continues there the next day.

## Your own documents

1. Replace the file in `data/` with your own: text, PDF, Word, HTML and many other formats.
2. Delete the folder `local_storage/vector_store/`, so that a new index is built.
3. For the evaluation, write your own questions and reference answers into `evaluation.yml`, and delete
   `evaluation/evaluation_vector_stores/` and any `*_checkpoint.jsonl` in `evaluation/evaluation_results/`.

## Where things are

| Path | Content |
|---|---|
| `src/main/resources/application.yml` | All settings of the chatbot |
| `src/main/resources/evaluation.yml` | All settings of the evaluation, with the questions |
| `src/main/java/wonderland/engine` | The index, the chat engine and the chat loop |
| `src/main/java/wonderland/models` | The helper LLM, HyDE and the reranker |
| `src/main/java/wonderland/evaluation` | The experiments, the judge and the four metrics |
| `stages/part1` to `stages/part6` | The complete project after each part of the course |
| [`DECISIONS.md`](DECISIONS.md) | What was built and why, the results, and what is still open |

Every setting can also be changed from outside for a single run, for example `WONDERLAND_USE_HYDE=true ./wonderland`.
