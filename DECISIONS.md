# What was built, and why

This is the record of the project: what was done, for which reasons, what went wrong on the way, and what is still
open. Claude (the AI in Claude Code) wrote the code and this text on 22 and 23 December 2026. "I" means Claude here.

## In short

- **Task:** build the course project in Java instead of Python, with the latest Java LTS and the latest Spring AI. It
  is a chatbot that answers questions about your documents (RAG), and a lab that measures how good the answers are.
- **Result:** the chatbot, the four stages of the lab and the project after each part of the course all run.
- **What helped most:** a reranker that chooses from 20 candidates. Two of the six test questions failed without it
  and are answered correctly with it. One got worse, see [Results](#results).
- **Where the numbers come from:** almost all of them from a small model, `gpt-oss:20b`, on a Mac. The chatbot and the
  first of the four stages have also run on Groq, see [The baseline on Groq](#the-baseline-on-groq).

## How I worked

1. **Read first.** I read the course completely before I wrote any code.
2. **Checked instead of remembered.** Spring AI 2.1.1 and Spring Boot 4.2.1 are newer than my training data. So I
   looked up how they behave in their source code, or tried it out.
3. **Built it part by part.** Parts 1 to 4 each ran with a real model before I went on. Parts 5 and 6 only had to
   compile at first; their real runs came later.
4. **Wrote tests that need no model.** The unit tests use a simulated LLM, so they need no key and no network.
5. **Measured.** All four stages of the lab ran with all six test questions.
6. **Followed up on odd results.** Most of the corrections below began with an answer that looked wrong. I then read
   what had really been sent to the model.

## Decisions

### Technology

**Java 25, Spring Boot 4.2.1, Spring AI 2.1.1.** The latest LTS and the latest releases on that day, as requested.

**One Java process and no other services.** The embedding model and the reranker run inside the Java process (ONNX
Runtime), and the index is a JSON file. You need a JDK and an API key, but no Python, no Docker and no database. The
price: the search compares the question with every chunk. That is fine for the 127 chunks of one book, but not for
millions. For those, another `VectorStore` from Spring AI can take its place.

**Groq through the OpenAI protocol.** Ollama speaks the same protocol. So a local model needs other settings, but no
other code.

**The local model is a switch, and it is off by default.** It takes 13 GB on the disk, and not every laptop has room
for that.

| Where | What you can change there |
|---|---|
| `.env`, the line `LOCAL_MODEL` | **The switch for this computer:** `on` is the local model with Ollama, `off` is Groq |
| `src/main/resources/application.yml`, the line `active: local-model-${LOCAL_MODEL:off}` | What counts when the line in `.env` is missing: the word after the colon |
| `src/main/resources/application-ollama.yml` | The settings of the local model, for example its name |

The switch is in `.env`, because this file is not in git. So every computer keeps its own setting, and a `git pull`
does not change it. Any other value, such as `true`, stops the final version before it sends anything. Otherwise it
would have counted as `off`, and questions that should stay on the computer would have gone to Groq. How to set up the
local model is in the [README](README.md#the-local-model-on-or-off).

**Two LLMs.** The large one writes the answers. A small one does everything else: it rewrites questions, summarises
the conversation and judges in the lab. Groq counts its limits per model, so this work does not use up the quota for
the answers.

**A complete project for every part of the course,** in `stages/`. This repeats code on purpose, so that every step
can be started and compared. The price: a correction has to be copied into several folders.

### Finding the right passages

**Chunks end where a sentence ends.** Spring AI's splitter also takes a line break for the end of a sentence. This
book has line breaks in the middle of sentences, so only 52 of 123 chunks ended with a complete sentence. Now only
`.`, `?` and `!` count, and all 127 do.

**A follow-up becomes a question of its own before the search.** With "And what did he say to her first?" alone, no
search can find the right passage. So the small LLM first turns it into a complete question. I compared Spring AI's
prompt for this with one that I had written. With theirs, the passage with the answer was among the best five for 13
of 16 questions, with mine for 11. So I kept theirs.

**The reranker is part of the search.** Spring AI has a separate step for working on the passages it has found. But
that step gets the user's original message, so the reranker would have compared the passages with "And what did he say
to her first?".

**HyDE is a wrapper around the embedding model.** An LLM writes a possible answer, and the search uses the average of
two vectors, the one of the question and the one of this answer. So a wrong guess cannot lead the search completely
astray. The index and the reranker don't change, and one setting switches HyDE on and off.

**The memory keeps the messages, but not the passages.** Otherwise every turn would add about 2,000 tokens to the
conversation. Above 2,000 tokens, the older messages are condensed into a summary.

### The evaluation

**My own four metrics.** Ragas, the library that the Python project uses, does not exist for Java, and the evaluators
that come with Spring AI only say yes or no to a whole answer. The class `Metrics` therefore calculates:

| Metric | Question |
|---|---|
| Faithfulness | Which share of the answer is backed up by the passages? |
| Answer Correctness | Does the answer state the same facts as the reference answer? |
| Context Precision | Are the useful passages at the top? |
| Context Recall | Which share of the reference answer is in the passages? |

**The LLM judges, Java calculates.** The judge fills in a form with small yes-or-no decisions and gives a reason
before each verdict. The score is calculated from it in Java, where unit tests can check it.

**The judge itself was tested,** with cases for which I had written down the right verdict myself. That changed its
prompts three times.

**"I don't know" gets no score for Faithfulness,** not a zero. Without claims there is nothing to check, so the answer
does not count in this average.

**Every scored question is saved at once.** The complete evaluation needs about 250 calls to the judge, and Groq's
free plan allowed 100 per day and model in December 2026. So a run has to survive the daily limit. A saved score is
only used again if every setting that influences it is still the same.

### Default settings

| Setting | Value | Reason |
|---|---|---|
| Chunk size, overlap | 384, 40 | The three sizes scored almost the same. With 512, 17 of 94 chunks are longer than the embedding model can read |
| Candidates for the reranker | 20 | The first scene of the book has rank 13 in the search. With 10 candidates, the reranker never sees it |
| Passages for the LLM | 5 | See the next section |
| HyDE | off | No gain in the lab, fewer right answers in the count without a judge, and one more LLM call for every question |
| Thinking level of the judge | low | `medium` did not judge better, but used 25 to 71 percent more tokens |

### Two passages or five: the decision I had to check again

I had set five passages as the default when only half of that row was measured. The complete result spoke against it:
the average was 0.64 with five passages and 0.73 with two. So I looked closer before keeping or changing it.

1. **The difference is noise.** The next stage of the lab measured the setting with five passages once more, without
   any change, and got 0.73 instead of 0.64. That is exactly the average of the supposed winner. The judge is one
   reason: of 46 prompts that it got more than once, only 32 received the same score every time.
2. **The average even rewards a wrong answer.** With two passages, the chatbot says that Alice's bottle has no label.
   That is wrong, but it repeats a passage about another bottle faithfully, so it gets the full score for
   Faithfulness.
3. **So I counted without a judge.** I took 16 questions with one clear fact as the answer, such as "DRINK ME" or
   "hedgehogs". The model got the chatbot's prompt, once with the best two and once with the best five passages, and a
   program checked whether the answer contains the fact:

| Passages for the LLM | Needed passage was included | Answer contains the fact | Tokens per answer |
|---|---|---|---|
| Best 2 of 20 | 10 of 16 | 9 of 16 | 1,107 |
| Best 5 of 20 | 13 of 16 | 15 of 16 | 2,255 |

No answer got worse with five passages, so five it is. The price is about twice as many tokens per answer. If that
matters more to you, set `reranker-top-n: 2` in `application.yml`.

The 16 questions are eight different ones, each rewritten twice by the model, and every answer was generated once.

## Results

Six questions, answered and judged by `gpt-oss:20b`:

| Stage | Configuration | Faithfulness | Answer Correctness | Context Precision | Context Recall | Mean |
|---|---|---|---|---|---|---|
| Baseline | 384 tokens, best 2 | 0.94 | 0.48 | 0.25 | 0.25 | 0.48 |
| Chunking | 256 tokens, best 2 | 1.00 | 0.44 | 0.42 | 0.25 | 0.53 |
| | 384 tokens, best 2 | 0.87 | 0.46 | 0.42 | 0.39 | 0.54 |
| | 512 tokens, best 2 | 0.73 | 0.46 | 0.50 | 0.50 | 0.55 |
| Reranker | 10 candidates, best 2 | 0.75 | 0.48 | 0.67 | 0.62 | 0.63 |
| | 10 candidates, best 5 | 0.88 | 0.58 | 0.58 | 0.68 | 0.68 |
| | 20 candidates, best 2 | 1.00 | 0.51 | 0.75 | 0.65 | 0.73 |
| | 20 candidates, best 5 | 0.67 | 0.55 | 0.75 | 0.60 | 0.64 |
| HyDE | Off (20 candidates, best 5) | 0.65 | 0.60 | 0.75 | 0.93 | 0.73 |
| | On | 0.86 | 0.63 | 0.74 | 0.77 | 0.75 |

How to read this:

- **Differences below about 0.1 mean nothing** with six questions and this judge. Two settings were measured twice,
  and their averages were 0.48 and 0.54 (384 tokens, best 2), and 0.64 and 0.73 (20 candidates, best 5).
- **The reranker is a real gain.** Without it, the chatbot does not find the first scene of the book or the Rabbit's
  watch. With 20 candidates, both answers are right.
- **It also costs something.** The question about the bottle was right in the baseline. The reranker prefers a scene
  with a different bottle, and now the chatbot names the right label but the wrong effect.
- **HyDE did not help.** In the lab, one answer got better (the bottle, now with the right effect) and another one got
  worse (the first scene). In the count without a judge, 12 of the 16 answers contained the fact with HyDE, and 15
  without it. Two of the lost answers were about why the White Rabbit is in a hurry: the model invented a story about
  the court of the Queen of Hearts, and the search followed it to the wrong scenes. Every question also needs one more
  LLM call, about 1,000 to 1,200 tokens. So HyDE stays off.

### The baseline on Groq

The table above comes from the Mac, because the first Groq key was rejected. With a new key, I repeated the first
stage on Groq. For all six questions, the search found exactly the same passages as on the Mac:

| Who answers and who judges | Faithfulness | Answer Correctness | Context Precision | Context Recall | Mean |
|---|---|---|---|---|---|
| Mac: `gpt-oss:20b` does both | 0.94 | 0.48 | 0.25 | 0.25 | 0.48 |
| Groq: `gpt-oss-120b` answers, `gpt-oss-20b` judges | 0.71 | 0.51 | 0.42 | 0.25 | 0.47 |

- **The larger model did not help.** I had expected better answers from it. But it fails at the same questions: it also
  describes the last scene of the book instead of the first, and it does not know about the Rabbit's watch either. The
  right passages were missing, so this can only be repaired in the search. That is what the reranker does.
- **The judge does not always decide the same way.** Context Precision only looks at the passages. For the question
  about the Caterpillar they were the same, and the score was 0.00 on the Mac and 1.00 on Groq. To the last question,
  both models answered "I don't know.", and that got 0.53 and 0.78.
- **So the almost equal averages prove little.** What counts is that the same questions failed.

## What went wrong on the way

| What happened | Cause | What I changed |
|---|---|---|
| Reading a plain text file failed | Two libraries want different versions of `commons-compress`, and Maven chose the older one | `pom.xml` sets version 1.28.0 |
| Only the first 100,000 characters of a document were read, 60 percent of the book | A default limit of Tika, without any message | The limit is off, and a unit test checks it |
| The correct answer "A watch." got no score | The judge saw only the answer, and two words are not a claim | The judge also sees the question |
| A completely wrong answer got no score instead of a bad one | The judge confused "the passages don't say this" with "I don't know" | It has to copy the words "I don't know" from the answer |
| The judge filled in its form in alphabetical order | Spring AI sorts the fields by name | `@JsonPropertyOrder` sets the order |
| One of 31 answers was empty | The model had used up all 1,024 tokens for thinking | The limit is 2,048 tokens |
| Old scores were used again after a change of the model settings | These settings were missing in the key of the saved scores | They are part of the key, and a unit test checks it |
| A document without text, such as a scanned PDF, was missing in silence | Nothing to index, and no message | The program names the file |
| Groq's limit per minute would have stopped the evaluation | Groq can ask for a long pause, but the client waits 8 seconds at most and gave up after 3 retries | It retries 10 times, for up to 80 seconds |
| On Groq, Context Precision failed for every question | Spring AI describes an `int` in a form with a `format`, and Groq allows that only for text. The local model had simply ignored it | The field is a `short`, and a unit test checks all forms of the judge |
| `LOCAL_MODEL=true` used Groq without a word | At first, the switch only knew `on`, and everything else counted as `off` | Any other value stops the program, and the chat names the model at the start |
| After cloning, only 62 of the 127 chunks would have been the same | Git was set to change line endings, also those of the book, and that shifts the chunks | `.gitattributes` keeps the files in `data/` exactly as they are |

## What was tested, and what was not

| What | How | Result |
|---|---|---|
| All six stages and the final version | Compiled with JDK 25 | No errors |
| Unit tests | 31 tests with JDK 25 and with JDK 27 | All pass |
| Chatbot of Parts 1, 2, 3 and 6 | Conversations with the local model | All of them answer, and Part 6 understands follow-ups. Not every answer is right, see [Results](#results) |
| Lab of Parts 4, 5 and 6 | Part 4 with all six questions, Parts 5 and 6 with one question and one metric | All of them run and save their results |
| First start | A copy without any downloaded models, with JDK 27 | Downloaded both models, built the index and answered |
| HyDE in the chat | Two questions, with a look at the logged requests | The model wrote its passages first, and both answers were right |
| Summary of old messages | A conversation with a limit of 80 instead of 2,000 tokens | Works, but the summary keeps the content and not the exact words: asked for the very first question, the chatbot named a later one |
| The switch for the local model | `on` and `off` in all seven versions, chats with both, and typical mistakes such as `true`, a missing model or a comment behind the value | Works, also without any key. Mistakes lead to a message |
| Evaluation | All four stages with the local model | See [Results](#results) |
| Groq: the chatbot | Part 1, and five questions to the final version | Works. Four of the five answers were right; the first words of the Caterpillar were wrong |
| Groq: the evaluation | The baseline with all six questions | Works after one fix (Context Precision, see above). A run that was cut off after five questions continued with the sixth |
| Groq's limits | A stand-in server with the same limits, to save the real ones | The limit per minute only slows the run down. At the limit per day it stops, and the same command continues later |

**Not tested:** the stages `chunking`, `reranker` and `hyde` on Groq, Windows, Linux, and real documents other than the
Alice book (only small test files, text and HTML).

## What is still open

1. **The other three stages on Groq.** They need about 220 calls to the judge, and the free plan allows 100 per day. So
   they take more than a day.
2. **More test questions.** Six are too few to tell similar configurations apart.
3. **Changed documents.** The index does not notice them. The [README](README.md#your-own-documents) says which
   folders to delete.

The course guide for this Java version, in English and Persian, is finished. It is not part of this repository, because
`docs/` is excluded from git on purpose.
