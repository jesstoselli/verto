# Verto para Mac

App de desktop em Compose Multiplatform, no mesmo repositório (`~/Repos/VertoApp`), reaproveitando `shared/domain`, `shared/data` e as telas de `composeApp`, que já compilam pra JVM. Data: 2026-10-27.

## Por que

A Jess anota coisas no WhatsApp pra ela mesma porque assim vê no notebook também. Com o Verto no Mac, sincronizando com o celular, a anotação vai direto pro lugar certo. Também serve de portfólio: um app KMP rodando em Android e desktop com o mesmo código.

## O que ele faz

- **Telas:** as mesmas do celular, numa janela redimensionável: lista, Sem pressa, modal, Rascunho, Ajustes e Tua semana. Layout de tela larga fica pra depois (decisão minha).
- **Login:** a tela "Conta e sync" de sempre. O token fica no Keychain do macOS (decisão minha).
- **Banco:** SQLite em `~/Library/Application Support/Verto/verto.db`, offline primeiro, sincronizando com a mesma API.
- **Lembretes:** sim, também no Mac, mesmo chegando nos dois aparelhos (decisão dela). Funcionam enquanto o app estiver aberto, inclusive com a janela fechada e o app só na barra de menu. Usam as mesmas regras do celular (períodos, hora com 30 min de antecedência, silêncio).
- **Barra de menu:** um ícone com "Nova tarefa", "Abrir Verto" e "Sair". "Nova tarefa" abre a janela direto no modal.
- **⌘N** na janela abre "Nova tarefa". Também aparece no menu do app.
- **Fechar a janela** não fecha o app: ele continua na barra de menu pra lembrar. "Sair" fecha de vez (decisão minha).
- **Instalação:** `.dmg` gerado pelo Compose, sem assinatura (botão direito > Abrir na primeira vez). Em desenvolvimento, `./gradlew :desktopApp:run`.

## Fora do escopo

- Atalho global (de qualquer app).
- Layout em colunas pra tela larga.
- Widget de desktop e notificações com o app fechado.
- Assinatura e notarização da Apple.

## Restrições

- Nenhuma mudança na API.
- Os testes JVM existentes continuam passando.
- Código em inglês, UI em português informal.
