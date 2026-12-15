# Resilient Bank 🏦🛡️

[![Android](https://img.shields.io/badge/Platform-Android-green.svg)](https://developer.android.com)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.2.10-blue.svg)](https://kotlinlang.org)
[![Compose](https://img.shields.io/badge/Jetpack%2520Compose-Material%25203-orange.svg)](https://developer.android.com/jetpack/compose)
[![Architecture](https://img.shields.io/badge/Architecture-MVVM%20%2B%20OfflineFirst-purple.svg)](https://developer.android.com/topic/architecture)

**Resilient Bank** é um aplicativo bancário moderno para Android desenvolvido com foco absoluto em **resiliência de rede, segurança de nível bancário e arquitetura offline-first**. O aplicativo foi construído seguindo rigorosamente os guias oficiais de boas práticas da Google.

---

## 🚀 Tecnologias e Bibliotecas Utilizadas

* **Linguagem:** [Kotlin 2.2](https://kotlinlang.org) com Coroutines & Flow (Programação Reativa Assíncrona).
* **Interface do Usuário:** [Jetpack Compose](https://developer.android.com/jetpack/compose) & [Material 3](https://m3.material.io/).
* **Injeção de Dependências:** [Dagger Hilt](https://dagger.dev/hilt/) (incluindo suporte a `HiltWorkerFactory` para Workers em segundo plano).
* **Banco de Dados Local:** [Room 2.8](https://developer.android.com/training/data-storage/room) + [SQLCipher](https://www.zetetic.net/sqlcipher/) (Criptografia AES-256 no disco).
* **Paginação de Alta Performance:** [Jetpack Paging 3](https://developer.android.com/topic/libraries/architecture/paging/v3-overview) + `RemoteMediator`.
* **Rede & Comunicação:** [Retrofit 2](https://square.github.io/retrofit/) & [OkHttp 4](https://square.github.io/okhttp/) (com `AuthInterceptor`, `TokenAuthenticator` e suporte a *Certificate Pinning*).
* **Processamento em Segundo Plano:** [WorkManager 2.10](https://developer.android.com/topic/libraries/architecture/workmanager) (`ReconciliationWorker` e `PruningWorker`).
* **Segurança de Credenciais:** [AndroidX Security Crypto](https://developer.android.com/topic/security/data) (`EncryptedSharedPreferences` protegido por hardware via Android Keystore).

---

## 🏛️ Arquitetura e Padrões de Projeto

O aplicativo adota o padrão **MVVM (Model-View-ViewModel)** combinado com a arquitetura **Offline-First (Single Source of Truth)**:

```mermaid
graph TD
    UI[Jetpack Compose UI] -->|Observa States & LazyPagingItems| VM[ViewModel]
    VM -->|Fornece Flow / PagingData| Repo[TransferRepositoryImpl]
    Repo -->|1. Lê / Grava Instantâneo| Room[(Room Database + SQLCipher)]
    Repo -->|2. Sincroniza em Segundo Plano| Api[Retrofit / Backend API]
    WorkMgr[WorkManager] -->|Reconcilia & Faz Expurgo| Repo
```

---

## 🛡️ Principais Funcionalidades de Resiliência e Segurança

### 1. Garantia de Idempotência contra Quedas de Rede (Sem Duplicar Cobranças)
Quando o usuário realiza uma transferência:
1. O app gera um identificador único de idempotência (`Idempotency-Key` UUID) no celular.
2. A transação é salva imediatamente no Room criptografado como `CREATED`.
3. O app envia a requisição HTTP ao servidor.
4. **Se a internet cair no meio do envio (`IOException`):** O status muda para `PENDING_CONFIRMATION` e o **WorkManager** agenda uma reconciliação automática assim que a conexão retornar.
5. **Reconciliação Inteligente:** Ao reconectar, o app consulta o servidor. Se o servidor já havia processado antes da queda, o status local apenas atualiza para `COMPLETED` (**zero risco de cobrança duplicada**). Se o servidor não recebeu, a requisição é reenviada com a mesma chave UUID.

### 2. Paginação Híbrida Avançada (`RemoteMediator` + Room)
* A interface exibe os dados instantaneamente (0ms) a partir do **Room Database local**.
* Conforme o usuário rola a lista para baixo, o `RemoteMediator` busca novas páginas (de 20 em 20 itens) no backend e as armazena no banco local de forma atômica.

### 3. Gestão Inteligente de Espaço (`PruningWorker`)
Para evitar que o banco local cresça infinitamente:
* **Expurgo por Idade:** Um worker em segundo plano roda a cada 7 dias limpando transações concluídas com mais de 30 dias.
* **Trava de Teto Máximo:** Garante que o Room mantenha no máximo os 100 registros mais recentes.
* *Nota:* Transações pendentes de reconciliação nunca são apagadas.

### 4. Criptografia Bancária Local (SQLCipher & EncryptedSharedPreferences)
* O banco SQLite do Room é totalmente criptografado com chave AES-256 gerada e guardada no *Android Keystore*.
* Tokens JWT de acesso e refresh são salvos em cofre criptografado (`EncryptedSharedPreferences`).

---

## 📱 Como Executar o Projeto

1. Certifique-se de ter o **Android Studio** (Koala ou superior) e o **JDK 17** instalados.
2. Clone ou abra o projeto na pasta raiz.
3. Certifique-se de que o backend (ex: servidor Spring Boot na porta `8080`) esteja rodando ou configurado.
4. Sincronize o projeto com o Gradle (`Sync Project with Gradle Files`).
5. Execute o app em um emulador ou dispositivo físico.

---

## 👨‍💻 Desenvolvido com Padrão de Mercado e Excelência Técnica
