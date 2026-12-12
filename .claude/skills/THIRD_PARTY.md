# Third-party skills

`secure-code-review`, `api-security` (with `api-top10-checklist.md`), `prompt-injection` and `container-security` (with `cis-benchmarks.md`) come from https://github.com/UnitOneAI/SecuritySkills at commit `70bc259bb01abb3015ad2ad859ad5253cbf0bcab` (2026-06-18).

Audited line by line on 2026-12-11 (no commands, downloads, network calls or hidden content). Edits from upstream:

- descriptions say "Use when the user asks for a security review" instead of "Auto-invoked";
- removed links to upstream-only files (fixer policy, finding schema, SARIF doc);
- prompt-injection: removed a third-party exploit-library link and an unverified citation, added an Agent Safety section;
- secure-code-review: bcrypt is adaptive, not memory-hard;
- container-security: Baseline Pod Security does not require dropping NET_RAW.

Not taken: `iac-security` (this repo has no Terraform/CloudFormation/Pulumi and upstream skill depends on a file not audited).

To update: fetch the new commit, diff against these files, audit the diff, keep the edits above, change the commit in each SKILL.md and here.

## License (MIT)

```
MIT License

Copyright (c) 2025 UnitOne.ai

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```
