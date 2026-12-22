# Jagoz

Aplicação web para apoio à gestão do GDUE: sócios, atletas, patrocinadores, eventos, bilhetes, pagamentos e ficheiros.

O repositório está dividido em dois blocos principais:

- `kotlin/project`: backend Kotlin + Spring Boot, organizado por módulos Gradle.
- `js`: frontend React + Vite.

A documentação da API está em `docs/openapi.yaml`.

## Índice

- [Arquitetura do Sistema](#arquitetura-do-sistema)
- [Requisitos](#requisitos)
- [Configuração](#configuração)
- [Como correr](#como-correr)
- [Como correr com Docker](#como-correr-com-docker)
- [Produção](#produção)
- [Contas de desenvolvimento](#contas-de-desenvolvimento)
- [Testes](#testes)
- [Documentação adicional](#documentação-adicional)
- [Guias de serviços externos](#guias-de-serviços-externos)
- [Segurança](#segurança)

## Arquitetura do Sistema

A aplicação segue uma arquitetura cliente-servidor distribuída:

```mermaid
graph TD
    Client[React Frontend - :5173] -->|API Requests /api| ViteProxy[Vite Dev Server Proxy]
    ViteProxy -->|Port :8080| SpringBoot[Spring Boot Backend]
    SpringBoot -->|Persistência| PostgreSQL[(PostgreSQL Database - :5432)]
    SpringBoot -->|Pagamentos| Stripe[Gateway Stripe]
    SpringBoot -->|Uploads| CloudflareR2[Cloudflare R2 Storage]
    SpringBoot -->|Notificações| SMTP[Servidor SMTP Gmail]
```

## Requisitos

- JDK 21
- Node.js 20 ou superior
- npm
- PostgreSQL 15 ou superior
- Docker, opcional mas recomendado para testes Gradle com base de dados
- Conta/credenciais Stripe, SMTP e Cloudflare R2 para executar todos os fluxos reais

## Configuração

1. Copiar o exemplo de ambiente:

```powershell
Copy-Item .env.example .env
```

2. Preencher os valores do `.env`.

Nunca submeter (commit) credenciais reais. O backend lê várias variáveis obrigatórias no arranque, incluindo `DB_URL`, credenciais SMTP (incluindo `EMAIL_FROM_NAME`), Stripe e R2.

3. Criar a base de dados PostgreSQL local:

```sql
CREATE DATABASE jagoz;
```

4. Aplicar o esquema e, se pretender dados de desenvolvimento, os dados de teste:

```powershell
psql "postgresql://postgres:postgres@localhost:5432/jagoz" -f kotlin/project/modules/repository-jdbi/src/main/resources/db/migration/V1__schema.sql
psql "postgresql://postgres:postgres@localhost:5432/jagoz" -f kotlin/project/modules/repository-jdbi/src/sql/insert-test-data.sql
```

O esquema é gerido por migrações Flyway (`kotlin/project/modules/repository-jdbi/src/main/resources/db/migration`), aplicadas automaticamente no arranque do backend. Sem dados de teste, basta criar a base de dados vazia e arrancar o backend. Se o esquema já existir (aplicado à mão ou pelo Docker), o Flyway regista-o como versão 1 e aplica só as migrações seguintes.

Alterações ao esquema fazem-se sempre com um ficheiro novo (`V2__descricao.sql`, `V3__...`). Nunca se edita uma migração já aplicada: o Flyway valida o checksum e recusa arrancar.

O `DB_URL` usado pela aplicação deve apontar para essa base de dados, por exemplo:

```text
DB_URL=jdbc:postgresql://localhost:5432/jagoz?user=postgres&password=postgres
```

## Como correr

Abrir dois terminais.

Terminal 1, backend:

```powershell
cd kotlin/project
./gradlew.bat :host:bootRun
```

Por omissão, o Spring Boot arranca em `http://localhost:8080`.

Terminal 2, frontend:

```powershell
cd js
npm install
npm run dev
```

Abrir `http://localhost:5173`. O Vite faz proxy de `/api` para `http://localhost:8080`, configurado em `js/vite.config.ts`.

## Como correr com Docker

Na raiz do repositório:

```powershell
docker compose up --build
```

Serviços expostos:

- Frontend: `http://localhost:5173`
- Backend: `http://localhost:8080`
- PostgreSQL: `localhost:5432`, base `jagoz`, user `postgres`, password `postgres`

O Compose aplica automaticamente `V1__schema.sql` e `insert-test-data.sql` quando o volume da base de dados é criado pela primeira vez. Para recriar a base do zero:

```powershell
docker compose down -v
docker compose up --build
```

O backend recebe placeholders para Stripe, SMTP e R2 se essas variáveis não existirem no ambiente. Isto permite arrancar a aplicação localmente, mas os fluxos reais de pagamentos, email e upload para R2 precisam de credenciais verdadeiras.

## Produção

O deploy de produção usa `docker-compose.prod.yml`:

- **Caddy** (`js/Dockerfile.prod` + `js/Caddyfile`): serve o build do React, encaminha `/api/*` para o backend e obtém o certificado HTTPS automaticamente. É o único serviço exposto (portas 80/443).
- **Backend**: sem porta exposta; cria/atualiza o esquema com Flyway no arranque.
- **PostgreSQL**: sem porta exposta; os dados de teste **nunca** são aplicados.

Num servidor com Docker e um registo DNS a apontar para ele:

```bash
cp .env.prod.example .env.prod   # preencher todos os valores
docker compose -f docker-compose.prod.yml --env-file .env.prod up -d --build
```

Se faltar alguma variável, o Compose recusa arrancar. Para testar localmente, usar `DOMAIN=localhost`.

**Primeiro administrador:** criar a conta pelo registo normal da aplicação e depois promovê-la:

```bash
docker compose -f docker-compose.prod.yml --env-file .env.prod exec postgres \
  psql -U jagoz -d jagoz -c "UPDATE jagoz.users SET role = 'ADMIN' WHERE username = '<username>';"
```

**Antes de abrir aos sócios:** a base de dados começa vazia. Na área de admin, configurar:

- uma época e ativá-la;
- os grupos e escalões de equipas, com os preços;
- o catálogo de patrocínios (opções de publicidade e locais no equipamento);
- as outras modalidades.

Sem isto, os registos de sócio, atleta e patrocinador e o pagamento de quotas não funcionam.

**Stripe:** criar no dashboard (modo live) um webhook para `https://<DOMAIN>/api/payments/stripe/webhook` e usar o respetivo `whsec_...` em `STRIPE_WEBHOOK_SECRET`.

## Contas de desenvolvimento

Quando `insert-test-data.sql` é aplicado, existem utilizadores de exemplo. A palavra-passe dos utilizadores inseridos é a mesma hash usada no script de seed (tomas123);

Exemplos de nomes de utilizador (usernames) presentes no seed:

- `tomas`, role `ADMIN`
- `tomas22`, role `SECRETARIA`
- `ana.costa`, role `NORMAL`
- `sponsor.atlantico`, role `NORMAL`

## Testes

Backend:

```powershell
cd kotlin/project
./gradlew.bat test
```

Os testes dos módulos que precisam de PostgreSQL usam `kotlin/project/docker-compose.yml`, com o serviço `db-tests` na porta `5433`.

## Documentação adicional

- API: `docs/openapi.yaml`
- Backend: `kotlin/project/README.md`
- Frontend: `js/README.md`
- Relatório e recursos do projeto: `docs/`

## Guias de serviços externos

Para configurar integrações reais em desenvolvimento/testes:

- Stripe: `docs/stripe_setup.md`
- Cloudflare R2: `docs/cloudflare_r2_setup.md`
- Email/SMTP: `docs/smtp_setup.md`

## Segurança

O ficheiro `.env` deve ficar apenas local. Se algum segredo real tiver sido partilhado ou submetido, deve ser substituído no fornecedor respetivo: Stripe, SMTP/email e Cloudflare R2.
