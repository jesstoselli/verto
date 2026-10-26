# Verto: lembretes

Estende "lista primeiro" (`2026-10-23-verto-list-first-design.md`) e "tarefas que se repetem" (`2026-10-23-verto-repeating-tasks-design.md`). App em `~/Repos/VertoApp`, Android (minSdk 26, targetSdk 36). Data: 2026-10-26.

## Por que

A Jess quer que o Verto a cutuque nas tarefas do dia em horários fixos e simples: manhã, tarde e noite. O objetivo é incomodar mesmo, uma notificação por tarefa, mas só pelo que ela escolheu.

## Metas

- Marcar, ao criar ou editar uma tarefa com dia, em quais períodos ela quer ser lembrada: Manhã, Tarde, Noite, um ou mais.
- Receber uma notificação por tarefa em cada período marcado, no dia da tarefa.
- Concluir a tarefa direto da notificação.
- Ajustar os horários dos três períodos nos Ajustes.
- Ver na aba "Sem pressa" quantas tarefas pendentes existem lá.

## Fora do escopo

- Horário livre por tarefa (só os três períodos).
- Adiar ("lembrar em 10 min").
- Lembrete em tarefas sem data.
- Alarme exato: decisão dela, aceitando alguns minutos de atraso.
- Widget, tile, compartilhar.

## Anti-metas

O recurso falhou, mesmo funcionando, se:

- chegar lembrete de tarefa já concluída, apagada ou de outro dia;
- uma tarefa comum atrasada continuar notificando;
- uma tarefa notificar duas vezes no mesmo período do mesmo dia;
- o app pedir a permissão de alarme exato.

## O modal

- Abaixo do "Urgente", a seção **"Me lembrar"** tem três pills de seleção múltipla: **Manhã**, **Tarde** e **Noite**. Cada pill mostra o horário configurado em texto menor; por exemplo, "Manhã 9:00". Nenhuma vem marcada por padrão.
- A seção só aparece quando a tarefa tem dia, ou seja, pelo menos uma data marcada. Ao marcar "Sem data", os lembretes são limpos.
- **Permissão:** ao salvar uma tarefa com lembrete pela primeira vez sem a permissão de notificação (Android 13+), o app pede a permissão do sistema. Se ela negar, a tarefa salva normalmente e o modal mostra uma vez a dica "Pra receber lembretes, libera as notificações do Verto nos ajustes do Android." (decisão minha: pedir ao salvar, não ao tocar na pill, pra não interromper a escolha).
- **Séries e cópias:** numa tarefa repetida, os lembretes fazem parte da série e valem pra todas as ocorrências, com a mesma regra de edição dos outros campos. Na criação de cópias para vários dias, cada cópia leva os mesmos lembretes.

## Quando um lembrete dispara

Para cada tarefa visível e não concluída, cada período marcado gera um lembrete:

- **No dia dela:** dispara no horário do período, no dia da tarefa (data local). O dia é o do calendário, não o lógico da "Virada do dia".
- **Já concluída** no momento do disparo: não notifica.
- **Atrasada, comum:** não notifica mais.
- **Atrasada, urgente:** continua notificando nos mesmos períodos todo dia, até ser concluída ou deixar de ser urgente.
- **Ocorrência de série perdida:** não notifica, porque some da lista.
- **Silêncio:** se o horário do período cai dentro do horário de silêncio, o lembrete é adiado pro fim do silêncio do mesmo dia (decisão minha). Vários lembretes adiados chegam juntos, um por tarefa.
- **Silêncio que atravessa a meia-noite** (padrão 22:00–08:00): se o fim do silêncio cai em outro dia de calendário, o lembrete daquele dia é descartado (decisão minha). Uma urgente atrasada lembra de novo nos períodos do dia seguinte; as outras não lembram.
- **Período que já passou:** salvar às 15:00 uma tarefa de hoje com "Manhã", ou mudar Manhã de 09:00 pra 16:00 depois de ele já ter disparado, não gera lembrete retroativo. Só disparam instantes futuros (decisão minha). Mudar um horário pra frente, no mesmo dia, gera lembrete no novo horário se aquela combinação (tarefa, data, período) ainda não notificou.
- **Sem períodos marcados:** uma tarefa, urgente ou não, nunca notifica.
- **Precisão:** inexata. O lembrete pode chegar até cerca de 10 minutos depois do horário, mais se o aparelho estiver parado há muito tempo. Não pedir `SCHEDULE_EXACT_ALARM` nem `USE_EXACT_ALARM`.
- **Sem duplicata:** a combinação (tarefa, data, período) notifica no máximo uma vez. Reagendar não pode duplicar.

## A notificação

- **Título:** o nome da tarefa.
- **Texto:**
  - com passos: "N de M passos faltando";
  - sem passos: o nome do período ("Manhã");
  - urgente atrasada: "Ficou de <dia>", com o dia no formato do cabeçalho, por exemplo "Ficou de ontem" (decisão minha).
- **Canal:** "Lembretes", com prioridade padrão (som e vibração do sistema).
- **Toque:** abre o app na lista.
- **Ação "Feito":** conclui a tarefa e todos os passos, igual à bolinha de concluir, e some a notificação. Funciona com o app fechado.
- Cada (tarefa, data, período) tem id próprio de notificação; uma nova não substitui outra.
- Concluir ou apagar a tarefa no app remove as notificações dela que ainda estiverem visíveis (decisão minha).

## Ajustes

Nova seção **"Lembretes"**:

- três campos de horário com a máscara 00:00 (Manhã 09:00, Tarde 14:00, Noite 19:00 por padrão), que salvam a cada edição válida, como o silêncio;
- validação: horários válidos e em ordem crescente, Manhã < Tarde < Noite; se não, mostra "Os horários precisam ficar em ordem: manhã, tarde, noite.";
- os horários ficam no aparelho (`SettingsStore`), não sincronizam;
- mudar um horário reagenda os lembretes.

## Aba "Sem pressa"

Uma bolinha discreta ao lado do nome da aba, com o número de tarefas pendentes sem data. A cor é neutra (`surfaceVariant` / `onSurfaceVariant`), nunca coral. Some quando o número é zero.

## Dados e sync

- **Tarefa:** ganha `reminders`, um conjunto de períodos (`morning`, `afternoon`, `evening`). No JSON de sync vai como `"reminders": ["morning","evening"]`, opcional; ausente = nenhum. Coluna nova no banco, migração só aditiva.
- **Série:** o registro da série guarda os lembretes do modelo, e as ocorrências geradas os copiam.
- **Outro aparelho:** os lembretes sincronizam com a tarefa. Em dois aparelhos, os dois notificariam (aceito).

## Agendamento

- Uma função pura no domínio decide os próximos disparos: dada a lista de tarefas, os horários, o silêncio e "agora", devolve os (tarefa, data, período, instante) futuros até um horizonte curto, por exemplo as próximas 24h.
- O Android agenda alarmes inexatos que sobrevivem ao modo soneca (`AlarmManager.setAndAllowWhileIdle` ou `setWindow`). No disparo, o receptor relê a tarefa e só notifica se ela ainda merece (não concluída, não apagada, ainda com aquele período, ainda no dia ou urgente).
- **Reagendar quando:**
  - o app abre;
  - uma tarefa muda;
  - um sync termina;
  - um horário ou o silêncio muda;
  - o aparelho reinicia (`RECEIVE_BOOT_COMPLETED`);
  - o fuso ou o relógio mudam;
  - depois de cada disparo.
- **Permissões no manifest:** `POST_NOTIFICATIONS`, `RECEIVE_BOOT_COMPLETED`. Nenhuma de alarme exato.

## Restrições

- Sem mudança na API.
- Sem dependência nova, salvo uma do próprio AndroidX já usado no projeto, se necessária.
- Offline primeiro: lembretes funcionam sem rede.
- UI em português informal; código em inglês.
- Migração do banco só aditiva.

## O que fica pra quem implementar

- AlarmManager direto ou WorkManager, desde que cumpra a precisão inexata e sobreviva a reinício e soneca.
- O horizonte de agendamento e a forma de evitar duplicata (ids determinísticos por tarefa, data e período).
- Os ícones da notificação e da ação.
- Testes e quebra em tarefas.
