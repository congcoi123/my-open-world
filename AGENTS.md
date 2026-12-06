# My Open World project guidance

Follow the TenIO Workbench division of shared protocol, application server, LibGDX client core,
LWJGL3 desktop and TeaVM browser modules. Use Java 21 and preserve server-authoritative gameplay.
Keep the gateway responsible for durable identity and ownership. Each worker drives its own
Engine clock and executes movement on its simulation writer.

Use explicit Java imports, braces and public JavaDocs. Run Maven Checkstyle and the live H2
smoke scenario before changing routing, handoff, or reconnection. Verify browser MessagePack
against the same gateway as the desktop SDK.
