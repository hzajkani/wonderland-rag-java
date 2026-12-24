# What was built, and why

This is the record of the project: what was done, for which reasons, what went wrong on the way, and what is still
open. Claude (the AI in Claude Code) wrote the code and this text between 22 and 24 December 2026. "I" means Claude
here.

## In short

- **Task:** build the course project in Java instead of Python, with the latest Java LTS and the latest Spring AI. It
  is a chatbot that answers questions about your documents (RAG), and a lab that measures how good the answers are.
- **Result:** the chatbot, the four stages of the lab and the project after each part of the course all run.
- **Where the answers come from:** by default from [OpenRouter](https://openrouter.ai), since 24 December 2026. Two
  lines in `.env` switch to Groq or to a model on your own computer.
- **What helped most:** a reranker that chooses from 20 candidates. Two of the six test questions failed without it in
  every run, and with it they were right in every run. A third one stays unreliable, see [Results](#results).
- **What it costs:** all four stages of the lab take about 15 minutes and less than 3 cents. One question to the
  chatbot costs less than a tenth of a cent.

## How I worked

1. **Read first.** I read the course completely before I wrote any code.
2. **Checked instead of remembered.** Spring AI 2.1.1 and Spring Boot 4.2.1 are newer than my training data. So I
   looked up how they behave in their source code, or tried it out.
3. **Built it part by part.** Parts 1 to 4 each ran with a real model before I went on. Parts 5 and 6 only had to
   compile at first; their real runs came later.
4. **Wrote tests that need no model.** The unit tests use a simulated LLM, so they need no key and no network.
5. **Measured.** All four stages of the lab ran with all six test questions, three times on OpenRouter and once with a
   local model.
6. **Followed up on odd results.** Most of the corrections below began with an answer that looked wrong. I then read
   what had really been sent to the model.

## Decisions

### Technology

**Java 25, Spring Boot 4.2.1, Spring AI 2.1.1.** The latest LTS and the latest releases on that day, as requested.

**One Java process and no other services.** The embedding model and the reranker run inside the Java process (ONNX
Runtime), and the index is a JSON file. You need a JDK and an API key, but no Python, no Docker and no database. The
price: the search compares the question with every chunk. That is fine for the 127 chunks of one book, but not for
millions. For those, another `VectorStore` from Spring AI can take its place.

**OpenRouter is the default service.** It passes every request on to one of the companies that run the model. One key
is enough for hundreds of models, and with some credit there is no daily limit. The price: it is not free, and your
questions and the passages go to one more company.

**Everything speaks the OpenAI protocol.** Groq and Ollama speak it as well. So another service needs other settings,
but no other code.

**Two switches in `.env`:**

| Where | What you can change there |
|---|---|
| `.env`, the line `LLM_PROVIDER` | `openrouter` or `groq` |
| `.env`, the line `LOCAL_MODEL` | `on` is the local model with Ollama and wins over the line above; `off` is the service |
| `src/main/resources/application.yml`, the lines below `active:` | What counts when a line in `.env` is missing: the word after the colon |
| `application-groq.yml` and `application-ollama.yml` in the same folder | The settings that are different for Groq and for the local model |

The switches are in `.env`, because this file is not in git. So every computer keeps its own setting, and a `git pull`
does not change it. Any other value, such as `true` or `grok`, stops the final version before it sends anything.
Otherwise it would have counted as the default, and questions that should stay on the computer would have gone to
OpenRouter. The [README](README.md#who-answers) explains how to use them.

**The local model is off by default.** It takes 13 GB on the disk, and not every laptop has room for that.

**OpenRouter chooses the company, and I did not fix one.** I sent one question 30 times. Seven companies answered, 28
answers were useful, and 2 said "I don't know". When I asked for certain companies, that happened in 3 of 63 cases. So
fixing one would not have made the answers better, and a failure of that company would have stopped the program.

**Every answer is searched for a hidden error.** OpenRouter sends the good status 200 before the model has written a
word. If the model fails after that, only the text of the answer says so. The client library does not notice, and half
an answer looks complete. `OpenRouterErrors` gives such an answer the status it should have had. Then the client asks
again.

**Two LLMs.** The large one writes the answers. A small one does everything else: it rewrites questions, summarises
the conversation and judges in the lab. It costs a third of the large one.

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

**The judge has the temperature 0.** I sent it 24 prompts, six times each. With the default temperature, 8 of them got
the same score every time, with 0 it was 15. The scores were also only half as far apart.

**Every scored question is saved at once.** The complete evaluation calls the judge about 250 times. On the way the
credit can run out, and Groq's free plan allows only 100 calls per day and model. So a run has to survive a stop. A
saved score is only used again if every setting that influences it is still the same, also the address of the service.

**A run stops when the next question would fail as well:** no credit, a wrong key, a used-up limit, an unknown model,
or no service at all. The reason is in the message, and the same command continues later. Any other error costs a
single score.

### Default settings

| Setting | Value | Reason |
|---|---|---|
| Chunk size, overlap | 384, 40 | Only with this size, every needed passage is among the 20 candidates for the reranker. Without a reranker, 512 scored a little better (0.57 against 0.49), but 17 of its 94 chunks are longer than the embedding model can read |
| Candidates for the reranker | 20 | The first scene of the book has rank 13 in the search. With 10 candidates, the reranker never sees it |
| Passages for the LLM | 5 | See the next section |
| HyDE | off | No clear gain in the lab, fewer right answers in the count without a judge, and one more LLM call for every question |
| Thinking level of the judge | low | `medium` did not judge better, but used 25 to 71 percent more tokens |

### Two passages or five: the decision I had to check again

I had set five passages as the default when only half of that row was measured. The complete result, then still with
the local model, spoke against it: the average was 0.64 with five passages and 0.73 with two. So I looked closer
before keeping or changing it.

1. **The judge cannot decide this.** The next stage of the lab measured the setting with five passages once more,
   without any change, and got 0.73 instead of 0.64. On OpenRouter, the setting with five got averages from 0.64 to
   0.78 in six runs, and the one with two from 0.67 to 0.77 in three.
2. **An average can even hide a wrong answer.** In one run, the setting with five passages had the highest average of
   all. But its chatbot said that Alice's bottle has no label. That is wrong, but it repeats a passage about another
   bottle faithfully, so it gets the full score for Faithfulness.
3. **So I counted without a judge.** I took 16 questions with one clear fact as the answer, such as "DRINK ME" or
   "hedgehogs". The model answered them three times with the best two and three times with the best five passages, and
   a program checked whether the answer contains the fact:

| Passages for the LLM | Needed passage was included | Answer contains the fact, three runs | Tokens per answer |
|---|---|---|---|
| Best 2 of 20 | 10 of 16 | 10, 10 and 9 of 16 | 1,070 |
| Best 5 of 20 | 13 of 16 | 13, 15 and 13 of 16 | 2,185 |

So five it is. The price is about twice as many tokens per answer. And one question got worse: with five passages, the
chatbot more often takes a later sentence of the Caterpillar for the first one (8 of 12 times, with two passages 2 of
6). If the tokens matter more to you, set `reranker-top-n: 2` in `application.yml`.

The 16 questions are eight different ones, each rewritten twice by the model.

## Results

Six questions on OpenRouter, answered by `gpt-oss-120b` and judged by `gpt-oss-20b`. Every number is the average of
three runs on 24 December 2026, and the last column shows the three means:

| Stage | Configuration | Faithfulness | Answer Correctness | Context Precision | Context Recall | Mean | Single runs |
|---|---|---|---|---|---|---|---|
| Baseline | 384 tokens, best 2 | 0.85 | 0.37 | 0.36 | 0.32 | 0.48 | 0.43, 0.49, 0.51 |
| Chunking | 256 tokens, best 2 | 0.98 | 0.44 | 0.30 | 0.29 | 0.51 | 0.51, 0.48, 0.53 |
| | 384 tokens, best 2 | 0.88 | 0.38 | 0.39 | 0.30 | 0.49 | 0.53, 0.48, 0.46 |
| | 512 tokens, best 2 | 0.93 | 0.44 | 0.56 | 0.37 | 0.57 | 0.63, 0.57, 0.52 |
| Reranker | 10 candidates, best 2 | 1.00 | 0.43 | 0.58 | 0.50 | 0.63 | 0.63, 0.63, 0.62 |
| | 10 candidates, best 5 | 0.83 | 0.54 | 0.64 | 0.59 | 0.65 | 0.68, 0.62, 0.66 |
| | 20 candidates, best 2 | 0.92 | 0.52 | 0.81 | 0.60 | 0.71 | 0.67, 0.70, 0.77 |
| | 20 candidates, best 5 | 0.91 | 0.54 | 0.75 | 0.75 | 0.74 | 0.74, 0.69, 0.78 |
| HyDE | Off (20 candidates, best 5) | 0.78 | 0.57 | 0.75 | 0.63 | 0.69 | 0.64, 0.67, 0.75 |
| | On | 0.90 | 0.53 | 0.75 | 0.68 | 0.71 | 0.71, 0.78, 0.65 |

How to read this:

- **Differences below about 0.1 mean nothing** with six questions and this judge. The same system got means from 0.43
  to 0.53 (384 tokens, best 2, six runs) and from 0.64 to 0.78 (20 candidates, best 5, six runs).
- **The reranker is a real gain.** It was ahead of the baseline in all three runs. Without it, the chatbot never found
  the first scene of the book or the Rabbit's watch. With 20 candidates, it got both right every time. With 10, the
  first scene was always wrong, because it has rank 13 in the search.
- **The question about the bottle stays unreliable.** The book has two bottles. The reranker prefers the wrong one, and
  only 3 of 15 answers had both the right label and the right effect.
- **HyDE did not help.** Its average was higher twice and lower once. In the count without a judge, 12, 12 and 11 of
  the 16 answers contained the fact with HyDE, and 13, 14 and 13 without it. Most of the lost answers were about why
  the White Rabbit is in a hurry: the model invents a story, and the search follows it to other scenes. Every question
  also needs one more LLM call, about 1,200 tokens and 9 seconds. So HyDE stays off.

### The same baseline with three services

The search found exactly the same passages every time:

| Who answers and who judges | Faithfulness | Answer Correctness | Context Precision | Context Recall | Mean |
|---|---|---|---|---|---|
| OpenRouter: `gpt-oss-120b` answers, `gpt-oss-20b` judges (three runs) | 0.85 | 0.37 | 0.36 | 0.32 | 0.48 |
| Groq: the same two models (one run) | 0.71 | 0.51 | 0.42 | 0.25 | 0.47 |
| Mac: `gpt-oss:20b` does both (one run) | 0.94 | 0.48 | 0.25 | 0.25 | 0.48 |

- **The larger model did not help.** I had expected better answers from it. But the questions about the first scene and
  the Rabbit's watch failed with every service, because the right passages were missing. This can only be repaired in
  the search, and that is what the reranker does.
- **Neither the judge nor the model always decides the same way.** The last question got the answer "I don't know." in
  all five runs, and scores from 0.40 to 0.78.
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
| `LOCAL_MODEL=true` asked the service on the internet without a word | At first, the switch only knew `on`, and everything else counted as `off` | Any other value stops the program, and the chat names the model and its address at the start |
| An error in an answer with the status 200 looked like a good answer (seen with a stand-in server) | OpenRouter sends the status before the model starts | `OpenRouterErrors` looks into every answer, and the client asks again |
| A run without credit would have been saved as complete, with gaps instead of scores | Only a rate limit (429) stopped a run | All errors that the next question would meet as well stop it |
| Scores from Groq would have been used again on OpenRouter | Both services call the model `openai/gpt-oss-120b`, and the key of the saved scores did not contain the service | Its address is part of the key |
| Without an API key, the first question ended with `401: Missing Authentication header` | Nobody had checked the key | The program checks it at the start and says which one is missing |
| The correct answer "I don't know" sometimes got 0 points | The default temperature of the judge | The temperature is 0 |
| After cloning, only 62 of the 127 chunks would have been the same | Git was set to change line endings, also those of the book, and that shifts the chunks | `.gitattributes` keeps the files in `data/` exactly as they are |

## What was tested, and what was not

| What | How | Result |
|---|---|---|
| All six stages and the final version | Compiled with JDK 25 | No errors |
| Unit tests | 50 tests with JDK 25 and with JDK 27 | All pass |
| Chatbot of Parts 1, 2, 3 and 6 | Conversations on OpenRouter | All of them answer, and Part 6 understands follow-ups. Not every answer is right, see [Results](#results) |
| Lab of Parts 4, 5 and 6 | One question each on OpenRouter | All of them run and save their results |
| First start | A copy without any downloaded models, with JDK 27 | Downloaded both models, built the index and answered, all in less than a minute |
| HyDE in the chat | Three questions | All three answers were right |
| Summary of old messages | A conversation with a limit of 80 instead of 2,000 tokens | Works, but the summary keeps the content and not the exact words: asked for the very first question, the chatbot did not know it any more |
| Evaluation | All four stages, three times on OpenRouter and once with the local model | See [Results](#results). 720 calls to the judge, and not one score is missing |
| The two switches | All three services in the final version, typical mistakes such as `true`, `grok`, a missing key or a missing model | Works. Mistakes lead to a message |
| Groq | Part 1, the chatbot, the baseline with all six questions, and the lab with its default of one question | Works after one fix (Context Precision, see above) |
| Groq's limits | A stand-in server with the same limits, to save the real ones | The limit per minute only slows the run down. At the limit per day it stops, and the same command continues later |
| OpenRouter's errors | Stand-in servers that run out of credit or hide an error in a good answer | Without credit the run stops, and it continues later. A hidden error is repeated, and no score is lost |

**Not tested:** the stages `chunking`, `reranker` and `hyde` on Groq, Windows, Linux, and real documents other than the
Alice book (only small test files, text and HTML). The local model has not run in the lab again since OpenRouter became
the default, only in a chat with the smaller `llama3.2:3b`.

## What is still open

1. **More test questions.** Six are too few to tell similar configurations apart.
2. **Changed documents.** The index does not notice them. The [README](README.md#your-own-documents) says which
   folders to delete.

The course guide for this Java version, in English and Persian, is finished. It is not part of this repository, because
`docs/` is excluded from git on purpose.
