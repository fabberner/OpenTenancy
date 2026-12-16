# Investigation: MCP interface for Claude

**Status:** Proposal (2026-11-27), **postponed**: decided on 2026-11-27 to implement it later; the open questions are answered when it is scheduled.
**Roadmap item:** Investigations – "MCP interface: read-only access for staff from Claude (custom connector, OAuth via Keycloak, same permissions and tenant isolation, switchable per organization, data processing agreement); implementation as its own feature afterwards".
**Result:** this document and ADR-032 (proposal). No code.

## 1. Goal

Staff ask Claude questions about their data – "Which leases end in the next three months?", "What does Jonas Schulz owe?", "Summarize the open tickets of Lindenhof" – and Claude answers from the application through a **Model Context Protocol (MCP) server**. Read-only: Claude never changes data. Tenants and owners (portal accounts) get no access.

## 2. How Claude connects

- **Custom connector:** in Claude (web, desktop, mobile, Cowork) a *custom connector* is the URL of a **remote MCP server** (Streamable HTTP). Claude calls it **from Anthropic's cloud**, so the server must be reachable from the internet – a local stack or a NAS in the home network does not work (see [operation](operation.md)). Claude Code can also use it and calls from the user's machine.
- **Plans:** custom connectors are available in all plans (Free limited to one). On Team and Enterprise only owners (Enterprise: roles with "Manage access to Libraries") add a connector for the organization; each user then connects with their own login.
- **Authorization:** the MCP authorization spec (version 2025-11-25) is OAuth 2.1:
  1. Claude calls the MCP endpoint without a token and gets `401` with a `WWW-Authenticate` header pointing to the **protected resource metadata** (RFC 9728) of our server.
  2. The metadata names our **authorization server** – Keycloak.
  3. Claude registers or identifies itself as an OAuth client, the user logs in at Keycloak (with MFA if set up) and consents; Claude receives an access token for our MCP resource (`resource` parameter, RFC 8707) and sends it with every call.
- **Client registration – three ways:**
  - **Client ID Metadata Document (CIMD):** preferred by the spec since 2025-11; the client's `client_id` is an HTTPS URL describing it. Keycloak supports it as an *experimental* feature (`--features=cimd`, client policy with the `client-id-metadata-document` executor; preview planned for 26.8). Claude Code, Claude Desktop and VS Code support it according to the Keycloak documentation.
  - **Dynamic Client Registration (RFC 7591):** optional in the spec, being phased out. Keycloak supports it, but open registration lets anyone create clients in the realm – needs a policy restricting redirect URIs.
  - **Pre-registered client:** a fixed Keycloak client for Claude with the redirect URI `https://claude.ai/api/mcp/auth_callback`; the owner enters client ID (and secret) under "Use your own OAuth client" when adding the connector. Simple and fully under our control; Claude Code needs a second client with loopback redirects (`http://localhost/…`, `http://127.0.0.1/…`).

## 3. Proposed design

### Server
- **In the backend, not a separate service:** a new module `mcp` exposes `POST /mcp` (Streamable HTTP, stateless) next to `/api/v1`. Its tools call the existing services, so permissions, row-level security and redaction work as for the UI. A separate service would duplicate the domain logic or have to call the REST API.
- **Library:** Spring AI's MCP server starter (`spring-ai-starter-mcp-server-webmvc`, Streamable HTTP) with its MCP security module (OAuth2 resource server, protected resource metadata), or directly the MCP Java SDK, which Spring AI builds on. Compatibility with Spring Boot 4 has to be checked at implementation time; if the starter lags behind, the SDK is used directly.
- **Tokens:** a separate audience/resource for MCP (`ot-mcp`), so a token issued for Claude is not accepted by `/api/v1` and vice versa. Short-lived access tokens (5–15 min) with refresh tokens; the user can revoke Claude's access in Keycloak's account console, an administrator in the user management.

### Who may use it
- **Per organization:** a setting "Access from Claude (MCP)" in the organization settings, **off by default**, switched by an administrator. When off, the MCP endpoint answers `403` for users of that organization.
- **Per user:** a new permission `MCP_ACCESS`, held by default by ADMIN and MANAGER (configurable later); CLERK, ACCOUNTANT and READONLY by decision (open question 3). Portal accounts (ADR-019) never.
- **Same rules as the UI:** tools use the same services and read what the user can read in the UI; sensitive contact fields only with `PERSONAL_DATA_READ` (decision 71); the tenant is bound from the user exactly as in requests (ADR-002).

### Tools (first version, read-only)
Tools are coarse, task-oriented queries, not a mirror of the REST API; they return compact JSON with links into the application (so the user can open the record).

| Tool | Returns |
|---|---|
| `search` | properties, units, contacts, leases, tickets matching a text |
| `get_property` | property with buildings, units, occupancy, vacancy |
| `get_lease` | lease with parties, rent, deposit, term, account balance |
| `get_contact` | contact with roles; address, phone and email only with `PERSONAL_DATA_READ` |
| `list_open_items` | arrears per lease and unit account, dunning level |
| `list_tasks` / `list_tickets` | open tasks and tickets with deadlines, filter by property |
| `list_deadlines` | lease ends, statement deadlines, rent increase dates (as on the dashboard) |
| `get_statement_status` | utility statements per property and year, status |

As in the UI, every staff member of the organization may read these data (the permission matrix only restricts changes, ADR-016); the only read restriction is `PERSONAL_DATA_READ` for sensitive contact fields.

**Not included:** bank accounts (IBAN), documents' file contents, audit log, portal request payloads with ID documents, anything writing. File contents and writing tools would be later, separate decisions.

### Protocol of use
- Every tool call is logged in the audit log (`MCP_TOOL_CALL`: user, tool, object type and ID, time) – **without** arguments or results that contain personal data, so the organization can see what was read through Claude.
- Rate limit per user (e.g. 60 calls per minute) to protect the database.
- Results are capped (e.g. 50 rows per call, with a hint to narrow the query).

## 4. Data protection (GDPR)

- **What leaves the application:** whatever a tool returns goes to Anthropic and becomes part of the conversation – names, addresses, rents, arrears of tenants. Anthropic is a **processor** of the organization that uses the connector.
- **Data processing agreement:** Anthropic offers a DPA (Art. 28 GDPR) for Claude **Team, Enterprise and the API**, not for Free and Pro. The organization setting should therefore require the administrator to confirm that the organization has a Team/Enterprise contract with DPA (checkbox with date, shown in the audit log); the application cannot verify the contract.
- **Third-country transfer:** according to most sources, inference runs in the US by default; the organization relies on the EU-US Data Privacy Framework / standard contractual clauses of the DPA and must record this in its record of processing activities. EU-only processing is available via Claude on AWS Bedrock or Google Vertex AI, which does not cover claude.ai connectors.
- **Data minimization:** tools return only what the question needs; no IBANs; contact details only with `PERSONAL_DATA_READ`; tools are documented so organizations can describe them in their records.
- **Retention:** conversation retention is governed by the organization's Claude settings and contract, not by us; the help chapter must say so.
- **Prompt injection:** texts written by tenants (requests, ticket descriptions, portal messages) end up in Claude's context and could contain instructions. Read-only tools limit the damage; such fields are marked as user-written content in the tool results. No tool may ever send emails, change data or reveal data of other organizations (RLS ensures the last).
- **Not legal advice:** the organization should involve its data protection officer before switching it on; the help chapter will say this.

## 5. Prerequisites and effort

- **Prerequisite:** an installation reachable from the internet with TLS and Keycloak in production mode – the self-hosting package ([operation](operation.md), section 5) or the later SaaS operation. With self-hosting, each customer decides: their server must be published to the internet (as for the portal) for claude.ai; Claude Code also works inside the customer's network, because it calls from the user's machine. Locally it can be developed and tested with Claude Code and the MCP Inspector against `localhost`.
- **Effort:** one feature of medium size – module `mcp`, eight tools on existing services, organization setting and permission, Keycloak clients/policies, audit entries, rate limit, tests (permissions per tool, tenant isolation, redaction, token audience), help chapter "Claude (MCP)" with setup for Team/Enterprise owners and for Claude Code.

## 6. Recommendation

1. Build the MCP server **inside the backend** as module `mcp`, Streamable HTTP, stateless, read-only, with the tools above.
2. **Keycloak stays the authorization server.** Start with **pre-registered clients** (one for claude.ai with `https://claude.ai/api/mcp/auth_callback`, one for Claude Code with loopback redirects) – stable and under our control; add **CIMD** once Keycloak supports it as a regular feature, so connectors work without entering a client ID.
3. Separate token audience `ot-mcp`; organization switch off by default with DPA confirmation; permission `MCP_ACCESS`; every call in the audit log.
4. Schedule it as its own roadmap item **after** the self-hosting package (operation), because claude.ai can only reach a public server. With self-hosting, the setup asks whether MCP is enabled for the installation at all (off by default), in addition to the organization switch.

## Open questions

1. **Priority:** decided 2026-11-27: later, after the self-hosting package.
2. **Client registration:** start with pre-registered clients (recommended) or wait for CIMD as a supported Keycloak feature?
3. **Roles:** which roles get `MCP_ACCESS` by default – ADMIN and MANAGER only (recommended), or also CLERK, ACCOUNTANT, READONLY?
4. **Personal data in results:** contact details only with `PERSONAL_DATA_READ` as in the UI (recommended), or never through MCP?
5. **Tools:** is the list in section 3 the right first scope? Anything missing (e.g. WEG house money, meeting resolutions, meter readings) or anything to drop?

## Sources (checked 2026-11-27)
- MCP specification, [Authorization (2025-11-25)](https://modelcontextprotocol.io/specification/2025-11-25/basic/authorization); [Aaron Parecki on client registration in the November 2025 spec](https://aaronparecki.com/2025/11/25/1/mcp-authorization-spec-update)
- Keycloak, [Integrating with Model Context Protocol](https://www.keycloak.org/securing-apps/mcp-authz-server); [AAIF: Keycloak as an MCP authorization server](https://aaif.io/blog/using-keycloak-as-an-mcp-authorization-server)
- Claude Help Center, [Custom connectors using remote MCP](https://support.claude.com/en/articles/11175166-get-started-with-custom-connectors-using-remote-mcp), [Use connectors](https://support.claude.com/en/articles/11176164-use-connectors-to-extend-claude-s-capabilities)
- Spring AI, [MCP security](https://docs.spring.io/spring-ai/reference/api/mcp/mcp-security.html), [Streamable-HTTP MCP servers](https://docs.spring.io/spring-ai/reference/2.0/api/mcp/mcp-streamable-http-server-boot-starter-docs.html), [spring-ai-community/mcp-security](https://github.com/spring-ai-community/mcp-security)
- Anthropic, [Data Processing Addendum](https://www.anthropic.com/legal/data-processing-addendum), [Regional compliance](https://claude.com/regional-compliance); [Heuking: Claude in the enterprise](https://www.heuking.de/en/news-events/newsletter-articles/detail/anthropic-claude-in-the-enterprise-data-protection-and-compliance-requirements-for-the-use-of-generative-ai.html)
