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
and it gets your questions and the passages that were found. [One switch](#the-local-model-on-or-off) replaces it with a
local model.

## Start

You need a JDK, version 25 or newer, and a [free API key](https://console.groq.com/keys) from Groq.

```
cp .env.example .env      # then put your key into .env
./wonderland
```

The first start downloads Maven, the libraries and two small models (about 225 MB) and builds the index. The library
that runs the models also puts about 200 MB of its own files into `~/.djl.ai`.

If Maven says `release version 25 not supported`, it has found an older Java. Point `JAVA_HOME` to a newer one. On a
Mac, use the first line for a JDK with its own installer, such as Temurin, and the second one for Homebrew:

```
export JAVA_HOME="$(/usr/libexec/java_home -v 25)"
export JAVA_HOME="$(brew --prefix openjdk)/libexec/openjdk.jdk/Contents/Home"
```

## The local model: on or off

By default, Groq answers. With [Ollama](https://ollama.com), a model on your own computer can do it instead: without a
key, without limits, and your documents stay with you. One line in the file `.env` switches between the two:

| Line in `.env` | Who answers | What it needs |
|---|---|---|
| `LOCAL_MODEL=off` | Groq, with `openai/gpt-oss-120b` | The key, but no space on the disk |
| `LOCAL_MODEL=on` | Ollama on this computer, with `gpt-oss:20b` | 13 GB on the disk and about 16 GB of free memory |

Without this line, the switch is off. Before you switch it on for the first time, download the model:

```
ollama pull gpt-oss:20b
```

- **Every computer has its own switch,** because `.env` is not in git. On a laptop without enough space, leave it off.
  The project never downloads this model by itself.
- **For a single run,** write it in front of the command: `LOCAL_MODEL=on ./wonderland`.
- **To see which model answers,** look at the first line of `./wonderland`. Any value other than `on` or `off` stops it.
  The older versions `part1` to `part6` do not check this. They use Groq for any other value.
- **To get the 13 GB back:** `ollama rm gpt-oss:20b`.
- **To use another local model,** change its name in `src/main/resources/application-ollama.yml`. It is set there three
  times.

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
judge. When none are left, the run stops. They come back one by one, about four per hour, and the same command
continues where the run stopped.

## Your own documents

1. Replace the file in `data/` with your own: text, PDF, Word, HTML and many other formats.
2. Delete the folder `local_storage/vector_store/`, so that a new index is built.
3. For the evaluation, write your own questions and reference answers into `evaluation.yml`, and delete
   `evaluation/evaluation_vector_stores/` and any `*_checkpoint.jsonl` in `evaluation/evaluation_results/`.

## Where things are

| Path | Content |
|---|---|
| `.env` | Your key and the switch for the local model; not in git |
| `src/main/resources/application.yml` | All settings of the chatbot |
| `src/main/resources/application-ollama.yml` | The settings that change when the local model is on |
| `src/main/resources/evaluation.yml` | All settings of the evaluation, with the questions |
| `src/main/java/wonderland/engine` | The index, the chat engine and the chat loop |
| `src/main/java/wonderland/models` | The helper LLM, HyDE and the reranker |
| `src/main/java/wonderland/evaluation` | The experiments, the judge and the four metrics |
| `stages/part1` to `stages/part6` | The complete project after each part of the course |
| [`DECISIONS.md`](DECISIONS.md) | What was built and why, the results, and what is still open |

Every setting can also be changed from outside for a single run, for example `WONDERLAND_USE_HYDE=true ./wonderland`.
