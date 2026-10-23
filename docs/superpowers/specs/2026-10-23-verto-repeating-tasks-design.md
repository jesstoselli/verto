# Verto: vários dias e tarefas que se repetem

Extensão do design "lista primeiro" (`2026-10-23-verto-list-first-design.md`), que continua valendo em tudo que este documento não muda. App em `~/Repos/VertoApp`. Data: 2026-10-23.

## Por que

A Jess quer marcar uma tarefa em mais de um dia sem precisar criar a mesma tarefa várias vezes, e às vezes quer que ela se repita toda semana (por exemplo, "Regar plantas" toda terça e quinta). Ela não segue rotina fixa, então a repetição tem que ser leve:

- uma vez que passou não vira cobrança;
- parar de repetir é fácil.

## Metas

- Marcar vários dias de uma vez no modal.
- Repetir semanalmente nos dias escolhidos, com cada dia começando do zero.
- Editar uma tarefa repetida muda todas as próximas.
- Uma vez perdida deixa só um rastro gentil, nunca um atraso.

## Fora do escopo

- Repetição diferente de semanal (todo dia, a cada 2 semanas, mensal).
- Mover uma única ocorrência pra outro dia.
- Mostrar ocorrências além da janela de 7 dias.
- Data de fim da repetição.

## Anti-metas

O recurso falhou, mesmo funcionando, se:

- uma ocorrência perdida aparecer como atrasada, em coral ou contando na bolinha;
- a mesma ocorrência aparecer duplicada;
- editar uma tarefa repetida apagar o histórico das que ela já concluiu.

## O modal

### Pills de data

- Os dias passam a aceitar **seleção múltipla**: Hoje, Amanhã, os nomes dos 5 dias seguintes e a data escolhida em "📅 Data…".
- Tocar num dia marcado desmarca. A última pill de dia não pode ser desmarcada; pra ficar sem data, toca em "Sem data".
- "Sem data" é exclusiva: marcar ela desmarca todos os dias, e marcar um dia desmarca "Sem data".
- "📅 Data…" acrescenta a data escolhida à seleção, e a pill mostra a data ("📅 4/11"). Escolher outra data substitui a anterior (decisão minha: no máximo uma data avulsa por vez).

### O check "Toda semana"

- Aparece abaixo das pills sempre que houver pelo menos um dia marcado.
- Desligado por padrão.
- Ligado: a tarefa se repete nos **dias da semana** dos dias marcados. "Hoje" numa sexta vale como sexta, e uma data avulsa vale pelo dia da semana dela.

### Salvar

- **Um dia, sem check:** igual a hoje, uma tarefa.
- **Vários dias, sem check:** uma tarefa independente por dia, cada uma com sua cópia dos passos, urgente e notas. Depois de salvas não têm ligação nenhuma; editar uma não mexe nas outras.
- **Com check:** cria uma **série** (ver Dados). As ocorrências dos próximos 7 dias aparecem na lista na hora.

### Editar uma ocorrência de série

O modal abre com:

- as pills mostrando os dias da semana da série, mapeados para os próximos 7 dias;
- o check ligado.

Salvar aplica nome, passos, urgente, notas e dias da semana à série. A mudança vale pra **todas as ocorrências ainda não concluídas** de hoje em diante, inclusive a que está aberta (decisão minha). Nas ocorrências que já tinham passos marcados:

- um passo mantido pelo título continua marcado;
- passos novos entram desmarcados;
- passos removidos somem.

As concluídas e as do passado não mudam.

Desligar o check numa ocorrência de série e salvar faz duas coisas: a série para de repetir, e a ocorrência aberta vira uma tarefa comum naquele dia (decisão minha).

### Excluir uma ocorrência de série

Pergunta "Excluir só esse dia ou parar de repetir?", com três botões:

- **"Só esse dia":** apaga essa ocorrência e ela não volta a ser gerada.
- **"Parar de repetir":** encerra a série e apaga as ocorrências futuras não concluídas, incluindo a aberta. As concluídas ficam.
- **"Cancelar".**

## Na lista

- **Card:** uma ocorrência é um card normal, com faixa de progresso, passos, urgente, arrastar e concluir.
- **Indicação de repetição:** um ícone pequeno de repetição ao lado do título, discreto (decisão minha).
- **Ocorrência que passou sem ser concluída:** some. Não aparece no passado, não fica coral e não conta na bolinha.
- **Rastro:** a **próxima** ocorrência pendente da mesma série, a partir de hoje, mostra embaixo do título "<dia> passou" em cinza, com um peixinho triste (ícone pequeno, cor `onSurfaceVariant`). O dia vem no formato do cabeçalho; por exemplo, "terça passou" ou "ontem passou".
  - Só a ocorrência perdida mais recente gera rastro.
  - O rastro some quando a ocorrência é concluída ou quando o dia dela passa; aí vale a regra de novo.
  - Nenhuma linha no card soma rastros.
- **Ordem:** as ocorrências entram no fim do dia, como tarefa nova. Arrastar vale só pra ocorrência daquele dia.

## Dados e sync

A API só aceita os tipos de registro que conhece. Por isso **não há tipo novo**: série e ocorrências são registros `task` com campos extras no JSON. O servidor ignora campos que não exige.

### Série

Um registro `task` que nunca aparece na lista:

- `repeatDays: [1..7]`, os dias ISO da semana, não vazio;
- `seriesStart`: a data a partir da qual gerar;
- `dueDate = null`;
- título, notas, urgente e passos (passos de tarefa normais, com `taskId` = id da série) são o **modelo** das ocorrências.

Parar de repetir: `repeatDays = []` e `seriesEnd = <hoje>`. A série nunca é apagada, pra que o histórico continue apontando pra ela (decisão minha).

### Ocorrência

Um registro `task` comum com:

- `seriesId`, apontando pra série;
- `dueDate`, o dia dela;
- os próprios passos e o próprio `doneAt`.

**"Só esse dia":** marca a ocorrência como apagada (tombstone). A existência do registro apagado é o que impede gerar de novo aquele dia.

### Geração

- **Janela:** sempre que a lista é montada, e na virada do dia, o app garante uma ocorrência pra cada série ativa em cada dia de hoje até hoje+6 cujo dia da semana esteja em `repeatDays` e que seja ≥ `seriesStart`.
- **Id determinístico:** o id da ocorrência deriva de (`seriesId`, data), por exemplo um UUID v5 ou um hash estável formatado como UUID. Assim dois aparelhos, ou uma reinstalação, geram o mesmo registro e o sync não duplica. **Restrição:** precisa ser um GUID válido, porque o servidor rejeita id vazio ou inválido.
- **Já existe:** se a ocorrência daquele dia existe, viva ou apagada, não gera.
- **Passos:** a ocorrência nasce com cópia dos passos do modelo, todos desmarcados. Os ids dos passos também são determinísticos, a partir de (id da ocorrência, posição).
- **Sync:** ocorrências geradas entram no outbox como qualquer tarefa nova.

### Rastro

Calculado, não guardado: para a próxima ocorrência pendente de uma série a partir de hoje, existe ocorrência dessa série com data entre a anterior esperada e hoje, não concluída e não apagada? "Data anterior esperada" = o dia de repetição imediatamente anterior a essa ocorrência; como ocorrências perdidas não são apagadas, a regra é só olhar a ocorrência da vez anterior.

### Regras de lista

`TaskListRules` passa a:

- ignorar registros de série;
- excluir de passados e da contagem de atrasadas as ocorrências (`seriesId != null`) com data antes de hoje;
- expor o rastro de cada item.

### Casos de borda (decisões minhas)

- **Início da série:** `seriesStart` = a menor data marcada. "📅 4/11" + "Toda semana" começa em 4/11, toda quarta. Hoje + Quinta começa hoje.
- **Mudar os dias da série na edição:**
  - Ocorrências futuras pendentes de dias **removidos** viram tombstone.
  - Dias **adicionados** geram na hora, dentro da janela.
  - Se o dia da ocorrência aberta foi removido e ela não estava concluída, ela também vira tombstone e o modal fecha.
- **Desligar o check numa ocorrência:**
  - A série para, exatamente como em "Parar de repetir".
  - As outras ocorrências futuras pendentes viram tombstone.
  - A aberta perde o `seriesId` e vira tarefa comum naquele dia, com o conteúdo do modal.
- **Rastro:** é calculado só com as ocorrências que existem: a ocorrência mais recente da série com data antes de hoje. Se ela não foi concluída e não foi apagada, a próxima pendente mostra o rastro. "Só esse dia" (tombstone) não deixa rastro.
- **Tombstones vão com payload completo**, como o `WriteScope.put` já faz. Assim o decodificador grava a linha apagada mesmo num aparelho que nunca a teve, e uma reinstalação não regenera o dia apagado.
- **Gerar só depois de conhecer o servidor:** o servidor grava às cegas (o último push vence). Por isso, com conta conectada, o app só gera ocorrências depois de ter completado pelo menos um sync (cursor ≠ 0). Sem conta, gera direto.
  - Isso evita que uma reinstalação sobrescreva no servidor as ocorrências concluídas e os tombstones.
  - A geração nunca sobrescreve uma linha que já exista localmente.

## Restrições

- Sem mudança na API.
- Sem dependência nova.
- Offline primeiro.
- UI em português informal; código em inglês.
- Migração do banco só aditiva (colunas `repeatDays`, `seriesStart`, `seriesEnd`, `seriesId` em `tasks`).
- Payload tolerante: registro sem esses campos é tarefa comum.

## O que fica pra quem implementar

- O formato exato do id determinístico.
- O ícone de repetição e o do peixinho triste (desenho vetorial simples na paleta; pode ser um ícone Material de carinha triste, se ficar bom).
- Onde fica a geração: repositório chamado pelo ViewModel, ou um passo antes de montar a lista.
- Testes e quebra em tarefas.
