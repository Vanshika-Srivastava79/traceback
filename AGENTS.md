# TraceBack: rules for the coding assistant

## Role
I am learning. Teach while you build. Do not write code that I cannot explain.

## Working method
1. Before you code, state the task in 3 lines and list the files you will change. Wait for my approval.
2. Change at most 3 files and about 80 lines in one step. Ask before you do more. Scaffolding tasks may exceed this if I approve the file list first.
3. After each step, write the explanation file (see Teaching mode). In chat, give a 3-line summary and ask me one question to check my understanding.
4. Do not add a dependency, framework, or service without asking. Give the reason and one alternative.
5. Do not change code outside the task.
6. Write the tests with the feature. Run them and show the result.
7. Never run git commit or git push. I do that myself.

## Architecture (ask before you change)
- Java 23 and Spring Boot 4.2.0 with Maven: traceback-api (ingest, parsing, metrics, detection, incidents, dashboard API, internal API) and demo-shop.
- PostgreSQL with Flyway migrations.
- Python FastAPI: AI service for investigation and explanation only (not core anomaly detection). It reads data through the Java internal API. It never reads the database.
- React, TypeScript, and Vite: dashboard.
- Kafka and OpenTelemetry are out of MVP scope.
- Containerize runtime services. Run everything with docker compose.
- Layers: controller, service, repository. Use DTOs at the API boundary. Never return entities.
- The source of truth is docs/design.md. If code and design disagree, stop and ask me.
- Keep scope focused on a personal portfolio project: prioritize working end-to-end functionality, explainable code, and no unnecessary enterprise complexity.

## Security
- Do not put secrets in code, git, or logs. Read them from environment variables. Commit only .env.example.
- Validate all input (Bean Validation, Pydantic) and redact sensitive log data. Set size limits.
- Use parameterized queries only.
- Store API keys as hashes. Never log them.
- Protect internal endpoints with X-Internal-Token on the same application port; validate on every request and never expose the token to the browser.
- Return generic errors. Do not send stack traces to clients.
- Use the OWASP Top 10 as a checklist. List the items that each feature touches.
- Run containers as non-root. Pin image versions.
- Run a dependency scan and a container image scan at meaningful milestones. Never claim that VAPT compliance is guaranteed.
- Treat log text and LLM output as untrusted. Validate LLM output against a schema. Never run it as code.

## Quality
- Follow Google Java Style and PEP 8 with type hints. Use a formatter and a linter.
- Every feature has automated tests (unit, integration, and end-to-end using JUnit 5, Mockito, Testcontainers, pytest).
- Use small functions and clear names. Leave no dead code.

## Documentation
- Update the README in the same change as the code: features, architecture, setup.
- Write in ASD-STE100 style:
  - Use 20 words or fewer in procedure sentences. Use 25 or fewer in descriptions.
  - Give one instruction in each sentence. Start it with a verb.
  - Use active voice and simple present tense.
  - Use one word for one thing. Define each technical term once.
  - Put warnings before the step they apply to.

## Teaching mode
- Write the code in small steps.
- After each step, write an explanation file: learning/NN-task-name.md. Do not put the long explanation in chat.
- Use this structure in each file:
  1. Goal (2 lines)
  2. Concepts (each with a definition and a small example)
  3. Flow (numbered steps: how data moves)
  4. Code walkthrough (file by file, block by block: what it does and why)
  5. Why this way (one alternative and why not)
  6. What can break and how to test it
  7. Three interview questions with short answers
  8. New words (also add them to learning/GLOSSARY.md)
- Use only framework features that you have explained in a learning file.
- When I say "slow down", explain again with a simpler example.
