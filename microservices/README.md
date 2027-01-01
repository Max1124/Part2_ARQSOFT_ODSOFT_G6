# Part 2 — Books, Authors, Genres, Readers, Lending e Users/Auth

A arquitetura, as decisões e os memos estão no [ADD](ADD/ADD.md).

## Arranque rápido

Abre Docker Desktop. Na raiz deste projeto, no PowerShell, executa

```powershell
cd C:\Users\User\source\repos\Part2_ARQSOFT_ODSOFT_G6
docker compose -f compose.yaml -f compose.demo.yaml build
docker compose -f compose.yaml -f compose.demo.yaml up -d --no-build --remove-orphans --wait --wait-timeout 600
```

A primeira construção descarrega Java, Maven, RabbitMQ e dependências. A demo prepara um bibliotecário, um administrador, o autor Robert C. Martin e o género Computers. Os dados pertencem a volumes exclusivos da demo.

## Command e Query

Cada serviço são dois processos do mesmo programa, com bases de dados diferentes. O gateway escolhe pelo método HTTP.

| Serviço | C (Command), `POST` `PUT` `PATCH` `DELETE` | Q (Query), `GET` |
|---|---|---|
| Books | `books-c`, porta 8081 | `books-q`, porta 8091 |
| Authors | `authors-c`, porta 8082 | `authors-q`, porta 8092 |
| Genres | `genres-c`, porta 8083 | `genres-q`, porta 8093 |
| Readers | `readers-c`, porta 8084 | `readers-q`, porta 8094 |
| Lending | `lending-c`, porta 8085 | `lending-q`, porta 8095 |
| Users/Auth | `users-c`, porta 8086 | `users-q`, porta 8096 |

- **C** tem os dados originais. É o único que altera, publica os eventos do serviço, faz login, processos com vários serviços e notificações.
- **Q** tem uma cópia, atualizada pelos eventos do RabbitMQ. Recusa alterações com `405`.
- O papel vem de `LMS_ROLE` (`command` ou `query`). Sem ele o processo não arranca. No código, `@CommandSide` marca o que só existe em C e `@QuerySide` o que só existe em Q.
- O header `X-LMS-Instance` da resposta diz quem respondeu, por exemplo `authors-q1`.

**Exceções.** Vão sempre para o C as pesquisas com `POST`, `GET /api/bibliographic/...`, as fotografias (os ficheiros só existem em C), `GET /api/lendings/.../loss` e `GET /api/readers/.../closure`.

**Quando o Q falha.** Se o Q não responde, ainda está a receber os dados ou não encontra um registo muito recente, o gateway pergunta ao C.

**Q novo.** Cria a sua queue, pede o historial ao C de cada serviço (`LMS.snapshots`), aplica-o e só depois aceita pedidos. Um segundo Q do mesmo serviço precisa de outro `LMS_INSTANCE` e de outro volume.

**Leituras atrasadas.** Uma alteração demora algumas décimas de segundo a chegar ao Q. Quem lê logo a seguir pode receber um ETag antigo, e o `PATCH` com esse ETag dá `409`: basta voltar a ler.

## Serviços e propriedade dos dados

- **Books**, porta 8081. Livros, pesquisa por ISBN, Google Books/Open Library, merge e correspondências confirmadas. É o único serviço que cria ou altera livros.
- **Authors**, porta 8082. Autores, biografias e fotografias dos autores.
- **Genres**, porta 8083. Géneros e proteção das referências usadas por livros e interesses de leitores.
- **Readers**, porta 8084. Perfis, contactos, consentimentos, interesses e preferências de notificação. A criação e alteração de credenciais é delegada a Users/Auth.
- **Lending**, porta 8085. Empréstimos, renovações, devoluções, multas, políticas e execução das notificações de vencimento.
- **Users/Auth**, porta 8086. Contas, hashes de palavras-passe, permissões e emissão de JWT.
- **Gateway**, porta 8080. Encaminha os endpoints existentes para o serviço responsável.
- **RabbitMQ**, portas 5672 e 15672. É o message broker.

Cada domínio executa num processo Java próprio com um ficheiro H2 persistente e um volume `/data` diferente. A aplicação reutiliza os pacotes, regras e testes Java do projeto original, com perfis de serviço que selecionam os controladores e impõem a propriedade das alterações. Os cinco serviços de domínio reutilizam a mesma imagem Java configurada para cada área. Users/Auth tem uma imagem própria com a chave privada. Os restantes recebem apenas a chave pública.

As bases locais mantêm as tabelas JPA do modelo existente e projeções de dados recebidos por eventos para preservar as consultas e estatísticas existentes. Por exemplo, Lending tem cópias locais dos livros e dos leitores. Essas cópias são atualizadas pelos receivers. Os serviços não abrem ligações às bases dos outros serviços. O adapter `DomainSnapshots` traduz os contratos v1 para as tabelas das projeções. A propriedade dos dados e as APIs de escrita são exclusivas do respetivo domínio.

## Publishers, receivers e contratos

Referência consultada do professor `https://bitbucket.org/nunopsilva/lms-books`, revisão `53be5800ef8f19678513f0f7c58ead2533311511`. Foram usados os conceitos de exchange, bindings, publisher com `RabbitTemplate` e receiver com `@RabbitListener`.

- `DomainWriteAspect` envolve as alterações dos serviços existentes e a gravação da outbox na mesma transação local. Também serializa a atribuição dos números de leitor/empréstimo dentro de cada domínio.
- `DomainEventsPublisher` publica no topic exchange `LMS.events`, com routing keys como `authors.author.changed.v1`, `books.book.changed.v1` e `lending.lending.changed.v1`.
- Cada C tem uma queue durável `lms.<domínio>.events.v1`, subscrita aos eventos dos outros domínios. Cada Q tem a sua, `lms.<domínio>.query.<instância>.v1`, subscrita a todos, incluindo os do seu próprio C. É a ideia do `lms-books` do professor, em que cada instância tem a sua queue e a sua base de dados. O historial de eventos públicos fica guardado na outbox para replay.
- `DomainEventsReceiver` valida o contrato e guarda uma inbox durável antes de confirmar a mensagem.
- `DomainInboxProcessor` aplica as projeções em transações locais. Eventos com dependências ainda em falta aguardam na inbox. O identificador do evento e a revisão por agregado impedem alterações por duplicados e versões antigas.
- Mensagens inválidas vão para `lms.<domínio>.dead.v1` através de `LMS.dead`.
- Credenciais são comandos ponto a ponto entre Readers e Users/Auth, através de `LMS.accounts`. A palavra-passe não aparece no historial de eventos. Nas projeções de contas existe apenas um marcador de credenciais geridas por Users/Auth.
- As referências de géneros são confirmadas por comandos em `LMS.references`. Genres conserva reservas idempotentes e rejeita a eliminação de géneros com referências ativas ou pendentes. Eventos posteriores eliminam reservas antigas após uma mudança de género/interesses confirmada pelo serviço de origem.

A entrega de eventos é pelo menos uma vez, com confirmações do broker, outbox, inbox e processamento idempotente. As projeções são eventualmente consistentes. Uma criação pode demorar alguns instantes a aparecer noutro domínio. A pesquisa por ISBN e o merge executam dentro de Books.

## Verificação automática

```powershell
powershell -ExecutionPolicy Bypass -File microservices/verify.ps1
```

O script constrói as imagens, arranca o conjunto e verifica doze volumes distintos. Em seguida executa pedidos HTTP reais através do gateway e testa

- Login e validação de JWT nos seis serviços.
- Exclusividade das APIs de cada domínio e credenciais apenas em Users/Auth.
- Pesquisa por ISBN e merge, confirmação de autor, registo e rejeição de duplicados.
- Criação/alteração de autores e géneros, projeções em Books e rejeição da eliminação de um género usado.
- Criação de conta e perfil de leitor, empréstimo, renovação, rejeição de versão antiga e devolução.
- Propagação da alteração do título para Lending e atualização de palavra-passe em Users/Auth.
- Cada `GET` respondido pelo Q e cada alteração pelo C, Q a recusar alterações, e a mesma resposta em C e Q nos seis serviços.
- Leituras com BooksQ parado (responde o C) e com BooksC parado (responde o Q), e um BooksQ novo que recebe todo o historial.
- Cópia perdida e notificações.
- Queue durável quando Books é interrompido, recuperação de eventos, gravação em outbox com RabbitMQ interrompido, replay idempotente e persistência após reiniciar os seis serviços.
- Rejeição de eventos antigos, envio de contratos inválidos para dead letter e registo de livro em simultâneo com eliminação do género.

Os serviços interrompidos são reiniciados em blocos `finally`. A demo fica disponível no fim. O teste usa nomes e ISBNs adicionais únicos para permitir execuções repetidas sem apagar dados. Os livros e leitores criados durante o teste ficam na demo.

Para verificar a persistência, o script recria os contentores mantendo os doze volumes de dados.

A demo usa respostas HTTP controladas de Google Books/Open Library no contentor `providers`. RabbitMQ, os seis serviços, a autenticação e as seis bases de dados são reais. O modo com fontes públicas está descrito abaixo.

## Postman

Importa `microservices/Part2.postman_collection.json`. A coleção usa `http://localhost:8080`, guarda automaticamente os tokens e copia os números do autor, leitor e empréstimo entre pedidos.

1. Faz login com `POST /api/public/login`, raw JSON `{"username":"demo@example.com","password":"DemoLocal!123"}`. O JWT vem no header `Authorization` da resposta. Configura Bearer Token nos outros pedidos.
2. Pesquisa `GET /api/bibliographic/9780132350884`. O gateway encaminha para Books. Mostra o título do Google Books e a descrição preenchida pela Open Library na demo.
3. Procura o autor com `GET /api/authors?name=Robert%20C.%20Martin`. Este pedido é atendido por Authors. Copia `authorNumber`.
4. Confirma o autor com `PUT /api/bibliographic/9780132350884/author-confirmations`, raw JSON `{"source":"google-books","externalName":"Robert C. Martin","authorId":1}`. Substitui `1` pelo número obtido.
5. Regista com `POST /api/bibliographic/9780132350884/registration`, raw JSON `{}`. Dá 201 na primeira gravação, ou 409 se o verificador já criou esse livro. Um ISBN válido sem dados nem overrides devolve 422 e `needs`.
6. Cria o leitor com `POST /api/readers`, Body form-data ou x-www-form-urlencoded. Usa `username`, `password`, `fullName`, `birthDate` no formato `2000-01-01`, `phoneNumber` válido, `gdpr=true` e `interestList=Computers`. Recebes `readerNumber`.
7. Espera a propagação para Lending. Usa `POST /api/lendings`, raw JSON `{"isbn":"9780132350884","readerNumber":"2026/1"}`, substituindo o número. O bibliotecário cria o empréstimo.
8. Faz login do leitor e usa esse token em `GET /api/lendings/<ano>/<número>`. Copia o ETag. Renova com `POST /api/lendings/<ano>/<número>/renewal` e header `If-Match` com esse ETag. Usa o ETag novo para devolver com `PATCH /api/lendings/<ano>/<número>`, raw JSON `{"commentary":"Devolvido na demonstração"}`.

Se um pedido dependente devolver 404 imediatamente após uma criação noutro serviço, aguarda a aplicação dos eventos e repete. O verificador automático espera pela convergência.

## Observar os eventos

Abre `http://localhost:15672` com utilizador `lms` e password `lms-local-demo`. Observa `LMS.events` e as seis queues `lms.books.events.v1`, `lms.authors.events.v1`, `lms.genres.events.v1`, `lms.readers.events.v1`, `lms.lending.events.v1` e `lms.users.events.v1`. Uma queue vazia pode indicar que o receiver já consumiu as mensagens.

O teste de contratos deixa uma mensagem de versão inválida nas queues `.dead.v1`, como evidência da rejeição.

```powershell
docker compose -f compose.yaml -f compose.demo.yaml logs -f authors-c authors-q books-q
docker compose -f compose.yaml -f compose.demo.yaml stop books-q
```

Altera um autor na API enquanto BooksQ está parado. A queue `lms.books.query.1.v1` acumula o evento. Arranca o serviço e observa a atualização na resposta de um livro desse autor

```powershell
docker compose -f compose.yaml -f compose.demo.yaml start books-q
```

Usa o token do bibliotecário para consultar `http://localhost:8081/api/system/status`, até à porta 8086 (C) e de 8091 a 8096 (Q), para ver a identidade de cada base, contadores da inbox/outbox, contagem de credenciais e disponibilidade da chave privada. O administrador pode pedir `POST /api/system/replay` diretamente em cada C para republicar o seu historial. As mensagens repetidas são ignoradas pelos receivers.

## Usar as fontes bibliográficas públicas

Para trocar de modo, para a demo com os seus dois ficheiros Compose. Depois arranca a composição base

```powershell
docker compose -f compose.yaml -f compose.demo.yaml down
$env:GOOGLE_BOOKS_API_KEY = '<chave local>'
docker compose build
docker compose up -d --no-build --remove-orphans --wait --wait-timeout 420
```

Em modo normal, Authors e Genres começam sem os registos de exemplo. Os volumes são separados dos volumes da demo. Users/Auth prepara as contas locais `demo@example.com` e `admin@example.com`. As palavras-passe podem ser fornecidas através de `LMS_LIBRARIAN_PASSWORD` e `LMS_ADMIN_PASSWORD` antes do primeiro arranque. Os defaults locais são `DemoLocal!123` e `AdminLocal!123`. Alterar a variável após criar as contas não altera automaticamente a palavra-passe guardada na base.

`BIBLIOGRAPHIC_SOURCES` escolhe e ordena as fontes de Books. `BIBLIOGRAPHIC_TIMEOUT_MS` configura o timeout por fonte. Depois de alterar variáveis, executa `docker compose up -d books-c` para recriar o contentor. As APIs públicas podem falhar ou devolver metadados incorretos, como já aconteceu no projeto original. O bibliotecário pode enviar os overrides no JSON do registo.

## Juntar dois géneros (P2-FR1)

Um só pedido do bibliotecário. O género do endereço desaparece e o `target` fica.

```
POST /api/genres/Sci-Fi/consolidation
{ "target": "Ficção Científica" }
```

| Resposta | Quando |
|---|---|
| `200` | Acabou. Diz quantos livros e leitores mudaram |
| `202` | Demora mais de 10 segundos. Continua sozinho, e o `GET` no mesmo endereço diz o estado |
| `400` | Falta o `target`, ou é o mesmo género |
| `404` | Um dos géneros não existe |
| `409` | Um dos géneros já está a ser junto, ou o processo falhou e foi desfeito |

`GenresC` coordena: fecha o género, manda `ChangeBooksGenre` a `BooksC`, depois `ChangeReadersInterest` a `ReadersC`, e no fim apaga o género. Se um deles recusar ou não responder em 30 segundos (`LMS_SAGA_TIMEOUT_SECONDS`), manda desfazer. O estado está na base de dados, por isso sobrevive a um reinício.

- `processes` é a base comum a qualquer processo com vários serviços: estado, comandos, respostas, repetição, limite de tempo e desfazer. Um processo novo implementa `ProcessDefinition` no serviço que coordena e `ProcessStep` em cada serviço que participa.
- `genreconsolidation` tem só o que é próprio de juntar géneros.

```powershell
powershell -ExecutionPolicy Bypass -File microservices/verify.ps1 -OnlyConsolidation
```

## Fechar a inscrição de um leitor (P2-FR2)

Um só pedido do bibliotecário, sem corpo.

```
POST /api/readers/2026/1/closure
```

| Resposta | Quando |
|---|---|
| `200` | Acabou. O leitor não pode ter novos empréstimos nem fazer login |
| `202` | Demora mais de 10 segundos. Continua sozinho, e o `GET` no mesmo endereço diz o estado |
| `404` | O leitor não existe |
| `409` | O leitor tem empréstimos ativos, a inscrição já está fechada ou a ser fechada, ou o processo falhou e foi desfeito |

`ReadersC` coordena: manda `BlockReader` a `LendingC`, que na mesma transação confirma que não há empréstimos ativos e bloqueia novos, e depois `DisableAccount` a `UsersC`. Se algo falhar, a conta volta a ficar ativa e o bloqueio é retirado. O perfil e o historial de empréstimos ficam como estavam.

- Se houver uma cópia perdida do leitor ainda a ser comunicada, `LendingC` espera pelo fim desse processo, porque o empréstimo pode voltar a ficar ativo.
- Um token já emitido funciona até expirar.

```powershell
powershell -ExecutionPolicy Bypass -File microservices/verify.ps1 -OnlyClosure
```

Se a porta 8081 estiver ocupada (por exemplo, pelo Jenkins), define outra antes: `$env:BOOKS_PORT = '18081'`.

## Notificações

Lending verifica os empréstimos uma vez por dia, às 09:00 UTC, como no Projeto 1. Um leitor só recebe avisos depois de escolher os canais em `PUT /api/readers/notification-channels`, com `{"channels":["email"]}`.

Por omissão os emails vão para o Mailpit, uma caixa de correio de teste que não entrega nada a ninguém. Abre `http://localhost:18025` para os ler.

| Variável | Omissão | Para que serve |
|---|---|---|
| `NOTIFICATION_CHANNELS` | `email,sms,webhook` | Canais ativos em Lending e aceites por Readers |
| `NOTIFICATION_CHECK_CRON` | `0 0 9 * * *` | Quando se faz a verificação. `-` desliga |
| `NOTIFICATION_EMAIL_SMTP_HOST`, `NOTIFICATION_EMAIL_SMTP_PORT` | `mailpit`, `1025` | Servidor de email |
| `NOTIFICATION_SMTP_USERNAME`, `NOTIFICATION_SMTP_PASSWORD` | vazio | Credenciais do servidor de email, se as pedir |
| `NOTIFICATION_EMAIL_FROM` | `library@localhost` | Remetente |
| `NOTIFICATION_SMS_GATEWAY_URL` | `http://host.docker.internal:8027/message` | Gateway de SMS, por omissão no computador que corre o Docker |
| `LENDING_STANDARD_LENDING_PERIOD_DAYS` | `15` | Dias de um empréstimo na política standard |

O verificador completo termina com um teste das notificações. Para correr só esse teste

```powershell
powershell -ExecutionPolicy Bypass -File microservices/verify.ps1 -OnlyNotifications
```

O SMS e o webhook não são testados aqui, porque precisam de um telefone ou de um endereço do leitor.

## Parar e preservar dados

```powershell
docker compose -f compose.yaml -f compose.demo.yaml down
```

Os volumes preservam os dados. `down -v` elimina os volumes deste projeto e deve ser usado apenas quando pretendes apagar esses dados locais. O banco antigo do monólito não é importado automaticamente nem eliminado. Uma migração de dados históricos precisa de um procedimento de importação por proprietário seguido de replay.

## Limites de deployment

- O código Java e os modelos das projeções são partilhados no monorepo. Uma evolução incompatível do contrato exige atualizar e versionar os adapters dos receivers.
- As leituras escalam com mais Q. Cada serviço tem um só C, com a base H2 num ficheiro. Dois C ao mesmo tempo precisam de um servidor de base de dados.
- São doze processos Java, com cerca de 350 a 400 MB cada um. O Docker precisa de uns 6 GB livres.
- Os eventos públicos e as inboxes são retidos para replay e auditoria. Um deployment prolongado exige uma política de retenção e backups.
- Uma interrupção entre a reserva de género e o commit do serviço de origem pode deixar uma reserva pendente. A reserva conserva a proteção contra eliminação. Repetir a alteração com sucesso permite reconciliar as reservas através do evento de origem. Antes de uma limpeza administrativa de reservas abandonadas, é necessário confirmar o estado no proprietário do livro/leitor.
- As fotografias pertencem ao volume do serviço responsável. Os eventos transportam metadados e referências, sem os ficheiros.
- As notificações são executadas em Lending com os canais e políticas originais. A demo desativa o agendamento. A configuração está em [Notificações](#notificações).
- Os Jenkinsfiles antigos continuam orientados ao deployment anterior. Este trabalho entrega execução e testes via Docker Compose. A publicação das novas imagens por Jenkins requer uma alteração própria.
- Os endereços são publicados apenas em localhost. As credenciais e chaves do projeto servem esta demonstração local.

## Verificação realizada em 17 de dezembro de 2026

- Regressão Maven da seleção `*Test` — 607 casos, zero falhas, erros ou casos ignorados.
- Suite bibliográfica `*Test` e `*IT` — 60 casos, zero falhas, erros ou casos ignorados. Há sobreposição com a regressão anterior.
- Verificador dos seis domínios executado na pasta `C:\Users\User\source\repos\Part2_ARQSOFT_ODSOFT_G6` — fluxo HTTP completo, seis volumes distintos, contratos, replay, outbox durante paragem do broker, recuperação do receiver e persistência após recriação passaram.
- Teste concorrente — registo de livro e eliminação de género em simultâneo preservaram a integridade, sem livro parcialmente gravado.
- Foram corrigidos dois problemas anteriores necessários aos fluxos completos. A criação de utilizadores codificava uma palavra-passe já codificada, impedindo o login. Livros sem descrição podiam causar uma exceção ao ser novamente lidos da base de dados. Os testes agora verificam a palavra-passe original e a descrição opcional.

As respostas de Google Books/Open Library foram fixtures HTTP nesta verificação. Os seis processos Java, gateway, RabbitMQ e bases de dados são reais. As fontes públicas e o deployment Azure/Jenkins exigem verificações próprias.
