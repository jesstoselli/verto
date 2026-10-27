# Verto: widget, repetição flexível, mover rápido, notas, resumo da semana e lembrete com hora

Estende "lista primeiro", "tarefas que se repetem" e "lembretes", que continuam valendo em tudo que este documento não muda. App em `~/Repos/VertoApp`. Data: 2026-10-27.

As seis entram uma por vez, cada uma na sua branch, integradas por rebase + fast-forward na `main`, sem push. A ordem é da menor pra maior: notas, mover rápido, repetição flexível, lembrete com hora, widget, resumo da semana.

Onde está escrito "decisão minha", é uma escolha minha que ela pode trocar.

## 1. Notas no card

As notas já existem no modal ("Notas, se precisar"), mas o card não mostra.

- O card de uma tarefa com notas ganha um ícone discreto de nota ao lado do título.
- A setinha passa a aparecer também quando a tarefa só tem notas. Ao abrir, as notas aparecem abaixo dos passos, em texto menor, com até 6 linhas e reticências depois disso (decisão minha).
- Links nas notas (http/https) ficam clicáveis e abrem no navegador.
- Tarefa repetida: as notas já fazem parte da série. Nada muda.
- Sem mudança de dados nem de API.

## 2. Mover rápido

- **Deslizar pra direita:** joga pra amanhã. Numa tarefa atrasada, também vai pra amanhã (decisão minha: "amanhã" é sempre o dia seguinte ao hoje lógico).
- **Deslizar pra esquerda:** abre um seletor com Hoje, Amanhã, os 5 dias seguintes, "📅 Data…" e "Sem pressa", com as mesmas pills do modal.
- **Feedback:** um aviso embaixo, "Movida pra amanhã", com "Desfazer".
- **Na nova data,** a tarefa entra no fim do dia. Lembretes e passos marcados continuam.
- **Concluída:** não desliza.
- **Ocorrência de tarefa repetida:** não desliza. Um toque longo ou a tentativa mostra "Tarefa repetida: muda os dias editando." (decisão minha, porque mover uma ocorrência sozinha ficou fora do escopo da repetição).
- **"Sem pressa":** deslizar pra direita leva pra amanhã, e pra esquerda abre o seletor.
- **Trazer as atrasadas:** quando a bolinha coral tiver número, o cabeçalho do primeiro dia passado ganha o botão "Trazer pra hoje". Ele move todas as pendentes de dias passados pra hoje, no fim da lista, com "Desfazer". Ocorrências de série perdidas não existem como atraso, então não entram.
- O arrastar pela alça continua igual.

## 3. Repetição flexível

O check "Toda semana" vira o seletor **"Repetir"**, com estas opções:

- **Não repetir** (padrão).
- **Toda semana:** igual hoje, nos dias da semana das pills marcadas.
- **A cada 2 semanas:** nos dias da semana marcados, semana sim, semana não. A semana da primeira data marcada é a semana "sim".
- **Todo dia útil:** de segunda a sexta. As pills ficam com o dia que ela marcou, que vira o início.
- **Todo mês:** no dia do mês da data marcada. Se o mês não tiver esse dia (31 em novembro), cai no último dia do mês (decisão minha).
- **A cada N dias:** um campo numérico de 2 a 30, contando a partir da data marcada.

Detalhes:

- "Todo mês" e "A cada N dias" usam uma data só. Se ela tiver vários dias marcados, vale o mais cedo, e um aviso pequeno diz isso (decisão minha).
- As ocorrências continuam sendo geradas na janela de 7 dias. Uma conta do dia 10 aparece na lista a partir do dia 3.
- Uma ocorrência perdida continua só deixando o rastro gentil.
- Editar, excluir e parar de repetir funcionam como hoje.
- **Dados:** `Repeat` ganha o tipo (`weekly`, `biweekly`, `weekdays`, `monthly`, `everyNDays`) e o intervalo. No JSON de sync, a série vai com `repeatKind` e `repeatEvery`, ambos opcionais. Ausentes = `weekly`, que é como as séries de hoje são lidas. Migração só aditiva. Sem mudança na API, porque o payload da tarefa é livre.

## 4. Lembrete com hora

- No "Me lembrar", depois de Manhã, Tarde e Noite, vem a pill **"⏰ Hora…"**. Ela abre um seletor de hora, e a pill passa a mostrar a hora escolhida ("⏰ 14:30"). Tocar de novo deixa trocar ou remover.
- Uma hora por tarefa, que pode conviver com os períodos (decisão minha).
- Valem as regras dos lembretes:
  - só no dia da tarefa;
  - não notifica se concluída;
  - urgente atrasada repete todo dia na mesma hora;
  - nada retroativo;
  - no máximo uma notificação por (tarefa, data). Trocar a hora depois que o lembrete do dia já tocou não gera outro naquele dia (decisão minha, na implementação).
- **Antecedência:** o lembrete dispara 30 minutos antes da hora (decisão dela). Assim, mesmo com o atraso do alarme inexato, ele chega antes do compromisso. Texto da notificação: "Às 14:30". Hora antes das 00:30 dispara à meia-noite do mesmo dia.
- **Precisão:** inexata, como os outros lembretes. Sem permissão de alarme exato.
- **Silêncio:** uma hora escolhida a dedo não é adiada pelo silêncio. Ela escolheu a hora, então toca (decisão minha).
- **Tarefa repetida:** a hora faz parte da série.
- **Dados:** `reminderTime` (`"14:30"`) na tarefa, opcional no sync. Migração aditiva. Sem mudança na API.

## 5. Widget

- O widget da tela inicial mostra o cabeçalho "Hoje" com a data, o "+" e as pendentes de hoje, incluindo as atrasadas, na ordem da lista.
- Cada linha tem:
  - a faixa da cor da categoria;
  - o título;
  - URGENTE quando for;
  - a bolinha de concluir.
- **Bolinha:** conclui direto do widget, sem abrir o app. Isso conta como concluir no app: marca os passos, entra no outbox e cancela os lembretes.
- **Toque no título:** abre o app na tarefa.
- **"+":** abre o app direto no modal de nova tarefa, com Hoje marcado.
- **Sem pendentes:** mostra "Nada pra hoje." e o peixinho.
- **Redimensionável:** o tamanho padrão mostra cerca de 4 tarefas, e a lista rola quando o widget é maior.
- **Atualização:**
  - quando uma tarefa muda;
  - quando um sync termina;
  - na virada do dia.
- **Tema:** segue o tema do app, com a paleta betta.
- **Só tarefas de hoje**, sem atalho pro Rascunho (decisão dela).
- **Tecnologia:** Jetpack Glance, uma dependência nova do AndroidX.

## 6. Resumo da semana

- No domingo, a partir das 18:00, e na segunda-feira, aparece no topo da lista um card "Tua semana", que pode ser dispensado. Tocar nele abre o resumo. Dispensar esconde até o domingo seguinte (decisão minha). Não tem notificação.
- **O resumo** é uma folha só de leitura, sobre a semana de segunda a domingo:
  - **"N tarefas feitas"** e "M passos".
  - **Por categoria:** uma barra horizontal por categoria, na cor dela, com o número. As sem categoria entram em cinza.
  - **O dia mais cheio:** "Quinta foi o dia mais cheio: 7 feitas."
  - **Repetidas:** "Regar plantas: 2 de 2", uma linha por série ativa.
- **O que não tem:** meta, comparação com a semana anterior, pendências ou atrasos. Nada de cobrança.
- **Semana vazia:** "Semana tranquila." com o peixinho.
- Também dá pra abrir a qualquer hora em Ajustes > "Tua semana" (o app não tem menu; decisão minha). Mostra a semana atual se for domingo e, nos outros dias, a última semana completa.
- Usa as tarefas concluídas guardadas no aparelho. O app hoje esconde as feitas depois de uma semana mas não apaga, então dá pra contar. Se faltar histórico, conta o que tiver.

## Restrições

- Offline primeiro. Tudo funciona sem rede.
- Migrações de banco só aditivas.
- Sem mudança na API.
- UI em português informal, código em inglês.
- Dependência nova só o Glance (widget).
