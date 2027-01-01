<div align="center">

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="frontend/public/sambryx/logo-full-dark.svg">
  <img src="frontend/public/sambryx/logo-full-light.svg" alt="Sambryx" width="280">
</picture>

**English** | [Русский](README.ru.md)

[![CI](https://github.com/AndreyJVM/sambryx/actions/workflows/ci.yml/badge.svg?branch=master)](https://github.com/AndreyJVM/sambryx/actions/workflows/ci.yml)
[![CodeQL](https://github.com/AndreyJVM/sambryx/actions/workflows/codeql.yml/badge.svg?branch=master)](https://github.com/AndreyJVM/sambryx/actions/workflows/codeql.yml)
[![Release](https://img.shields.io/github/v/release/AndreyJVM/sambryx?color=blue&logo=github)](https://github.com/AndreyJVM/sambryx/releases)
[![Java 21](https://img.shields.io/badge/Java-21-596675)](pom.xml)
[![Apache 2.0](https://img.shields.io/badge/license-Apache_2.0-596675)](LICENSE)

**Manage Samba file servers on Linux over SSH.**

See who has a file open, check access to a share and restore a previous Samba configuration from your browser.

[Install](#docker-installation) · [Architecture](docs/architecture.md) · [Recovery](docs/configuration-backups.md) · [Releases](https://github.com/AndreyJVM/sambryx/releases) · [Documentation (RU)](https://andreyjvm.github.io/sambryx/)

<img src="docs/assets/screenshots/dashboard.png" alt="Demo dashboard with service status, sessions, open files and disk usage" width="900">

</div>

## How it works

Nginx terminates HTTPS. A Spring Boot service serves the React interface and connects to the selected Linux host over SSH. Samba keeps the files and accounts on that host. The managed server needs no Java runtime.

| Task | What to check |
| --- | --- |
| Investigate a connection | Review sessions and open files on the dashboard. Browse paths under **Storage and files** at `/ui/storage`. |
| Diagnose access | [Check permissions](docs/access-diagnostics.md) before changing an account or share. |
| Restore configuration | [Compare a backup](docs/configuration-backups.md) with the active `smb.conf`. After restoring, check the service and SMB access. Configuration backups do not include shared files. |

## Docker installation

Pull the Linux amd64 image without signing in to GHCR.

```bash
docker pull ghcr.io/andreyjvm/sambryx:0.17.0
```

[Release files and SHA-256](https://github.com/AndreyJVM/sambryx/releases/tag/v0.17.0) · [Runtime checks](https://github.com/AndreyJVM/sambryx/actions/runs/53138588135)

For one administrator with an existing Samba server, start with the
[quick start](docs/quickstart.md): a prebuilt image, Docker Compose and HTTPS through Nginx.
The panel host needs Docker Engine, Compose and a trusted TLS certificate;
JDK, Maven and Node.js are not required for installation.

Before signing in, prepare the [server](docs/server-setup.md) and
[trusted SSH host keys](docs/ssh-host-keys.md). Sign in with the server's SSH credentials;
there is no separate panel account.

The [production guide](docs/production.md) covers installation commands, `.env`,
readiness checks and an optional bundled Samba node.
For an existing installation, see [migration to Sambryx](docs/renaming.md).

## Local development and testing (Sandbox)

The isolated Sandbox starts a Samba/SSH server container and builds a local panel image,
so you can test without changing your real server. Use the launcher to build the environment,
wait for services and remove temporary containers, networks and volumes when finished.

**Linux / macOS:**
```bash
./scripts/sandbox/run-sandbox.sh
```

**Windows (Git Bash / WSL):**
```bash
bash scripts/sandbox/run-sandbox.sh
```

### How the Sandbox works

1. Builds frontend and backend on the host using the local Maven `.m2` cache.
2. Starts Docker Compose services:
   - `samba-node`: Ubuntu with Samba and SSH (SSH port `2222`, SMB ports `1445` and `1139`).
   - `web`: the local panel at `http://localhost:8080/ui`.
3. Removes temporary containers and volumes when the launcher exits (Ctrl+C or Enter).

See [docker/README.md](docker/README.md) for details and configuration options.

## Distribution

Sambryx ships as a Docker image with JRE 21 and manages Samba servers over SSH.
Java is not required on the managed server. A single standard panel image is used;
Debian/Ubuntu are the target server and host families.
Test environments use Ubuntu 22.04 and 24.04 Samba nodes; this does not establish
support for every Debian/Ubuntu version. See the [distribution guide](docs/distribution.md)
for validation limits and Astra status.

## Development

Docker uses the packaged JAR with the frontend included. Run `./mvnw clean package`
before building a local Docker image. The [distribution guide](docs/distribution.md)
describes artifact checks and packaging commands.

### Requirements

- Java 21 (JDK)
- Node.js 20+ and npm 10+
- Docker and Docker Compose (for Sandbox)
- Python 3 (for JAR validation in Sandbox)

### Build

```bash
# Build without tests
./mvnw clean package -DskipTests

# Run tests on Linux with GNU tools
./mvnw test

# On macOS, run backend fixtures in disposable Linux instead
bash scripts/test-linux.sh

# Check code style (Spotless)
./mvnw spotless:check

# Apply formatting
./mvnw spotless:apply
```

### Run the backend from an IDE

Main class: `mari.samba.SambryxApplication`.

Build the frontend first (`cd frontend && npm run build`), or start the Vite development server:

```bash
cd frontend
npm run dev
```

Vite serves `http://localhost:5173/ui/` and proxies API requests to `http://localhost:8080`.

## Browser testing

Browser smoke tests use Java/JUnit and Playwright against the built UI with isolated API
fixtures; no Samba server is needed. See the [testing guide](docs/testing.md) for commands,
coverage boundaries and CI troubleshooting.

## License

Distributed under the MIT License. See [LICENSE](LICENSE).
