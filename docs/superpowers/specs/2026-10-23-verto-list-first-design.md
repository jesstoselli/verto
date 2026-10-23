# Verto: lista primeiro

Redesenho do app Android do Verto (KMP/Compose, `~/Repos/VertoApp`). Data: 2026-10-23.

## Por que

O Verto foi desenhado pra alguém que precisa ser guiada: rotinas fixas penduradas em âncoras, filtro de energia decidindo o que aparece, e "Só 1 coisa" mostrando um passo de cada vez. A Jess (TEA + TDAH + AH/SD) entende tudo isso, mas não consegue usar o app. Ela não segue rotina fixa e prioriza bem sozinha. Esconder o resto da lista atrapalha, porque ela quer saber o que vem pela frente e se preparar.

Ela relatou dois pontos concretos:

- Quis anotar "Lavar roupas brancas" quebrada em passos, que é como ela se motiva, e o app pareceu tão confuso que ela desistiu.
- Ver só o próximo passo esconde o resto e não deixa ela se preparar.

O novo Verto é uma lista de tarefas organizada por dia. A ordem é ela quem decide, adicionar é rápido, e os passos ficam à vista quando ela quiser.

## Metas

- Ver de relance o que tem pra hoje, os próximos dias e o que não tem data.
- Adicionar uma tarefa, com passos, em poucos toques.
- Reorganizar a ordem do dia arrastando os cards.
- Saber, sem procurar, que ficou coisa pra trás.

## Fora do escopo

- Rotinas, âncoras, Plano A/C, registro de rotina.
- "Seu próximo passo", "Só 1 coisa" (o túnel) e "Tá grande demais".
- Seletor de energia do dia e energia por passo na interface.
- Ajustes "Volta depois de um tempo" e "Dia limpo", e a oferta de dia limpo ao abrir o app.
- Tarefas recorrentes (fica pra depois, se ela pedir).
- Notificações, widget, tile e share (eram o Plano 5; ele será repensado depois deste trabalho).

## Anti-metas

O redesenho falhou, mesmo funcionando, se:

- o app decidir a ordem por ela ou esconder tarefas que ela marcou;
- uma tarefa mudar de dia sozinha;
- adicionar uma tarefa voltar a exigir uma tela de edição cheia de opções.

## O que fica

- **Identidade visual:** paleta betta, tema escuro preferido, Average Sans e Encode Sans Condensed, cards dobrados.
- **Rascunho:** a anotação rápida de qualquer coisa, inclusive o que não é tarefa.
- **Ajustes:** "Virada do dia", "Horário de silêncio" e "Conta e sync".
- **Sync:** offline primeiro, com a API em https://verto-api.billfolder.app.

## Navegação

Duas áreas principais: **Tarefas** (a lista) e **Rascunho**. Ajustes continua acessível a partir da lista.

**Decisão minha:** uma barra inferior com dois itens, Tarefas e Rascunho, e uma engrenagem no canto do topo da lista abrindo Ajustes. Quem implementar pode mover a engrenagem se ela brigar com as abas.

## A tela de tarefas

Duas abas no topo, como botões grandes lado a lado.

### Aba 1: os dias

- **Nome da aba:** "Hoje" quando a lista está no hoje. Conforme ela rola, o nome acompanha o dia que está no topo ("Amanhã", "Domingo", "Ontem"...). Ao tocar na aba já selecionada, a lista volta pro Hoje.
- **Ao abrir:** a lista começa no Hoje.
- **Pra baixo:** Amanhã e os dias seguintes até completar 7 dias a partir de hoje. Esses dias aparecem mesmo vazios, com "Nada marcado.", pra ela poder adiantar coisas. Depois disso só aparecem os dias que têm tarefa (decisão minha, pra não virar uma lista infinita de vazios).
- **Pra cima:** os dias passados que ainda têm tarefa pendente, e só esses. "Ontem" e "Anteontem" ganham esse nome; antes disso aparece o dia da semana, enquanto estiver dentro da última semana, e depois a data.
- **Cabeçalho de cada dia:** o nome em destaque e a data ao lado, por exemplo "Hoje sexta, 23/10", "Amanhã sábado, 24/10", "Domingo 25/10" ou "4 de novembro quarta". O cabeçalho gruda no topo enquanto o dia está na tela.
- **Dias a mais de um mês:** o nome é o mês e a data vem ao lado, no mesmo formato, por exemplo "Dezembro 12/12". "Mais de um mês" quer dizer a partir do mesmo dia do mês seguinte.
- **Dias passados com pendência:** o cabeçalho fica em coral e os cards ganham um contorno coral sutil.
- **Bolinha coral na aba:** mostra o número de tarefas pendentes em dias passados. Some quando o número é zero. Tocar nela leva até a atrasada mais antiga.
- **"Hoje" é o dia lógico:** respeita o ajuste "Virada do dia". Por exemplo, à 01:00 com virada às 04:00 ainda é ontem.

### Aba 2: "Sem pressa"

As tarefas sem data, todas visíveis, numa lista única com ordem manual.

### O card de tarefa

- **Faixa de progresso:** uma faixa colorida na lateral esquerda, que enche de baixo pra cima.
  - Com passos: a altura é passos feitos ÷ total.
  - Sem passos: vazia, e cheia quando a tarefa é concluída.
  - Concluir a tarefa sempre enche a faixa.
- **Título:** em uma linha. Embaixo vai uma linha secundária quando houver passos, por exemplo "3 de 4 passos faltando" ou "tudo feito".
- **À direita:** a etiqueta URGENTE (quando houver), depois a setinha (quando houver passos), depois a bolinha de concluir. A etiqueta nunca gruda no título.
- **Setinha:** mostra e esconde todos os passos, cada um com caixinha de marcar.
- **Marcar o último passo:** conclui a tarefa. Desmarcar um passo de tarefa concluída a desconclui (decisão minha).
- **Bolinha de concluir:** conclui a tarefa e marca todos os passos. Tocar de novo desconclui e mantém os passos como estão.
- **Tarefa concluída:** fica riscada no dia dela até a virada do dia; depois some da lista. Uma concluída num dia passado some na hora, porque passado só mostra pendências. Em "Sem pressa", a concluída fica riscada até a virada e depois some (decisão minha).
- **Tocar no título:** abre a tarefa pra editar no mesmo modal de criação.

### Ordem e arrastar

- **Arrastar:** pela alça (⋮⋮) do card, só dentro do mesmo dia ou dentro de "Sem pressa". Arrastar não muda a data; isso se faz editando a tarefa.
- **Tarefa nova:** entra no fim do dia dela.
- **Urgente não reordena nada:** só marca o card. A ordem é sempre dela.

## Criar e editar: o modal

Um botão flutuante (+) no canto inferior da tela de tarefas abre uma folha que sobe de baixo, com:

1. **Nome:** o campo já vem focado com o teclado aberto.
2. **QUANDO:** pills em uma linha que quebra.
   - "Hoje" e "Amanhã".
   - Os nomes dos 5 dias seguintes (numa sexta: Domingo, Segunda, Terça, Quarta, Quinta).
   - "📅 Data…", que abre um seletor de data.
   - "Sem data".
   - **Padrão:** a pill da aba atual. Na aba dos dias, o padrão é Hoje, ou o dia que está no topo; na aba Sem pressa, é Sem data.
   - **Data escolhida no calendário:** a pill mostra a data, por exemplo "📅 4/11".
3. **Urgente:** uma chave grande em coral, independente da data.
4. **PASSOS (opcional):** campos numerados. Enter num campo preenchido cria o próximo. Campo vazio é ignorado ao salvar.
5. **Salvar.** Fechar a folha sem salvar descarta a nova tarefa.

**Editar** usa o mesmo modal, preenchido. Aparece também "Excluir tarefa", e os passos podem ser reordenados e removidos.

**Decisão minha:** ao editar, fechar sem salvar pergunta se ela quer descartar as mudanças.

## Rascunho

Continua como está, com uma mudança: "Virar tarefa" abre o modal de criação com o texto do rascunho como nome. Ao salvar, o rascunho é marcado como processado. "Virar rotina" sai.

## Ajustes

Ficam:

- **Virada do dia:** de 00:00 a 06:00.
- **Horário de silêncio:** salvo a cada edição válida.
- **Conta e sync.**

Saem "Volta depois de um tempo" e "Dia limpo", e com eles a tela de oferta de dia limpo ao abrir o app.

## Dados

### O que é uma tarefa agora

- `title` e `notes`: notas ficam no modelo e no editor, mas não aparecem no card (decisão minha).
- `date` (data opcional): **o dia em que ela pretende fazer**, não um prazo.
- `urgent` (Boolean).
- `position` (Int): a ordem dentro do dia, ou dentro de "Sem pressa".
- `doneAt`.
- Passos: `title`, `order` e `doneAt`.

### Sync e a API

O servidor guarda cada registro como JSON e só exige alguns campos: tarefa exige `title` e `pinnedToToday`; passo exige `order`, `title`, `energy` e um dono. Por isso dá pra ir sem mudar a API:

- **Campos novos no payload da tarefa:** `urgent` e `position`. O campo `dueDate` continua sendo a data.
- **Campos legados:** `pinnedToToday` sai sempre `false` e `dueKind` sai `null`. Passos saem com `energy: "low"`.
- **Registros de rotina, âncora, evento de âncora, registro de rotina e energia do dia** que vierem do servidor são ignorados sem erro e sem estacionar em "parked". O app para de enviar esses tipos.
- **Leitura tolerante:** um payload antigo sem `urgent`/`position` é lido como `false` / posição pelo fim.

**Decisão minha:** os dados de rotina e âncora que já existem no aparelho são apagados na migração local, sem mandar exclusão pro servidor. Assim o servidor fica com eles intactos, caso um dia voltem.

### Migração das tarefas existentes

- **Fixada em hoje, com ou sem data** → data = hoje lógico, no dia da migração. **Decisão minha:** fixar era ela dizendo "vou fazer hoje", e isso vale mais que um prazo.
- **Com data e não fixada** (prazo firme ou "seria bom até") → mantém a data. **Decisão minha:** não vira urgente.
- **Sem data e não fixada** → "Sem pressa".
- **`position` inicial:** segue a ordem atual (data, depois criação).
- **Sync:** cada tarefa alterada pela migração entra no outbox como uma edição normal. Assim o servidor e qualquer reinstalação recebem a data e a posição novas.
- **Registro antigo vindo do servidor** (com `pinnedToToday: true` e sem `dueDate`, ou sem `position`): o decodificador converte na leitura pela mesma regra, usando o hoje lógico do momento em que chega.

**Decisão minha:** assumo um aparelho só, atualizado de uma vez. Por isso não há proteção contra uma versão antiga do app regravando tarefas por cima (ela perderia `urgent` e `position`, porque o sync é "última escrita vence"). Se existir um segundo aparelho, ele precisa ser atualizado junto.

## Restrições

- Android primeiro. O código compartilhado em `shared/` continua multiplataforma.
- Comportamento continua offline primeiro: tudo funciona sem rede e sincroniza depois.
- Textos da interface em português informal; código, nomes e comentários em inglês.
- Sem dependência nova sem necessidade. Arrastar pra reordenar pode ser feito à mão no Compose; usar uma biblioteca é escolha de quem implementar, desde que funcione em Compose Multiplatform.

## O que fica pra quem implementar

- Como estruturar a lista com abas, cabeçalhos grudados e o nome da aba mudando com a rolagem.
- Como implementar o arrastar.
- Animações, espaçamentos e o coral exato (os mockups usaram `#FF6B7A`), desde que tenha contraste no tema escuro e no claro.
- Quais regras de domínio, telas e testes antigos remover, e em que ordem.
- Como quebrar o trabalho em entregas.

Referência visual: os mockups da conversa estão em `.superpowers/brainstorm/*/content/` (`lista-do-dia.html`, opção B; `modal-nova-tarefa.html`; `abas-dias.html`; `atrasadas.html`, opção A). Valem pela estrutura e pelo comportamento, não pixel a pixel.
