# MCP Server Notes

- This server uses the [Spring AI MCP Server Boot Starter](https://docs.spring.io/spring-ai/reference/api/mcp/mcp-server-boot-starter-docs.html) with Streamable HTTP at `/mcp`.
- Keep the default listener on loopback because the server does not authenticate requests.
- Tool implementations should call the `core` Java library directly; do not call the REST API.
- Tool methods use Spring AI `@McpTool` annotations; see the [server annotations guide](https://docs.spring.io/spring-ai/reference/api/mcp/mcp-annotations-server.html).