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

The embedding model and the reranker run on your computer. Only the LLM is a service, by default
[OpenRouter](https://openrouter.ai), and it gets your questions and the passages that were found. One line in a file
[replaces it](#who-answers) with Groq or with a model on your own computer.

## Start

You need a JDK, version 25 or newer, and an [API key](https://openrouter.ai/settings/keys) from OpenRouter with a
little credit. A question to the chatbot costs less than a tenth of a cent. If you don't want to pay anything,
use [Groq](#who-answers).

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

## Who answers

Two lines in the file `.env` decide which service or model answers:

| Line in `.env` | Who answers | What it needs |
|---|---|---|
| `LLM_PROVIDER=openrouter` | OpenRouter, with `openai/gpt-oss-120b`. This is the default | `OPENROUTER_API_KEY`, and a few cents |
| `LLM_PROVIDER=groq` | [Groq](https://groq.com), with the same model | `GROQ_API_KEY`. The free plan has limits per minute and per day |
| `LOCAL_MODEL=on` | [Ollama](https://ollama.com) on this computer, with `gpt-oss:20b`, whatever `LLM_PROVIDER` says | 13 GB on the disk and about 16 GB of free memory, but no key. Your documents stay with you |

Without these lines, OpenRouter answers. Before you switch on the local model for the first time, download it:

```
ollama pull gpt-oss:20b
```

- **Your `.env` only has a key for Groq?** Then add the line `LLM_PROVIDER=groq`, or a key for OpenRouter.
- **Every computer has its own switches,** because `.env` is not in git. On a laptop without enough space, leave the
  local model off. The project never downloads it by itself.
- **For a single run,** write the switch in front of the command: `LLM_PROVIDER=groq ./wonderland`.
- **To see which model answers,** look at the first line of `./wonderland`. A wrong value or a missing key stops it
  before a question is sent. The older versions `part1` to `part6` do not check this. They use OpenRouter for any
  other value, and without a key they report the error `401`.
- **To use another model,** change its name: `model` and `helper-model` in `src/main/resources/application.yml`, and
  `judge-model` in `evaluation.yml`. OpenRouter has [hundreds of them](https://openrouter.ai/models). The local model
  is set in `application-ollama.yml`.
- **To get the 13 GB back:** `ollama rm gpt-oss:20b`.

OpenRouter passes every request on to one of many companies that run the model. In its
[privacy settings](https://openrouter.ai/settings/privacy) you can exclude those that store your data or train with it.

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

All four stages of the evaluation together ask 60 questions and call the judge about 250 times. On OpenRouter, that
took about 15 minutes and cost less than 3 cents on 24 December 2026. If the credit or a limit is used up, the run stops,
and the same command continues there later.

With Groq, a stage only asks the first question (`question-limit` in `application-groq.yml`). Its free plan allowed 100
requests per day and model in December 2026, and they come back one by one, about four per hour.

## Your own documents

1. Replace the file in `data/` with your own: text, PDF, Word, HTML and many other formats.
2. Delete the folder `local_storage/vector_store/`, so that a new index is built.
3. For the evaluation, write your own questions and reference answers into `evaluation.yml`, and delete
   `evaluation/evaluation_vector_stores/` and any `*_checkpoint.jsonl` in `evaluation/evaluation_results/`.

## Where things are

| Path | Content |
|---|---|
| `.env` | Your keys and the two switches; not in git |
| `src/main/resources/application.yml` | All settings of the chatbot |
| `src/main/resources/application-groq.yml` | The settings that change with Groq |
| `src/main/resources/application-ollama.yml` | The settings that change with the local model |
| `src/main/resources/evaluation.yml` | All settings of the evaluation, with the questions |
| `src/main/java/wonderland/config` | The settings as Java values, and how errors from OpenRouter are handled |
| `src/main/java/wonderland/engine` | The index, the chat engine and the chat loop |
| `src/main/java/wonderland/models` | The helper LLM, HyDE and the reranker |
| `src/main/java/wonderland/evaluation` | The experiments, the judge and the four metrics |
| `stages/part1` to `stages/part6` | The complete project after each part of the course |
| [`DECISIONS.md`](DECISIONS.md) | What was built and why, the results, and what is still open |

Every setting can also be changed from outside for a single run, for example `WONDERLAND_USE_HYDE=true ./wonderland`.
