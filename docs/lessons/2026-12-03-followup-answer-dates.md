# Preserve dates in filtered assistant history

The F2.2b review found that applying the question PII scrubber to a prior filtered
assistant answer removed dates used as references in follow-up questions.
`QaServiceTest` now passes a filtered answer containing `5/10/2026` through the
full repeat-question path and asserts that the next model request receives it
intact. The pipeline scrubs current and historical user questions before prompt
construction.
