# Verto: hábitos

App em `~/Repos/VertoApp` (Android e Mac) e API em `~/Repos/Verto`. Data: 2026-11-25.

## Por que

A Jess quer ver em quantos dias faz certas coisas, como yoga. Não é tarefa com dia marcado nem meta: é só marcar o dia em que fez e enxergar isso num calendário.

## O que tem

- **Aba "Hábitos"** no rodapé, no lugar da Rascunho (decisão dela). As anotações da Rascunho ficam guardadas e sincronizando; só a aba sai.
- **Lista de hábitos:** cada um com nome e cor da paleta das categorias (sem coral). Criar, renomear, trocar a cor e apagar, como nas categorias. Apagar pede confirmação e leva as marcações junto.
- **Cada hábito** é um cartão com:
  - o botão **"Fiz hoje"**, que marca e desmarca o dia de hoje (o dia lógico, que respeita a "Virada do dia");
  - um **calendário do mês**, com os dias feitos preenchidos na cor do hábito e setas pra ver os meses anteriores;
  - a contagem do mês: "12 dias em novembro".
- **Dia passado:** tocar no calendário marca ou desmarca, pra quando ela esquecer de registrar. **Dia futuro** não marca (decisão minha).
- **Fora:** meta, sequência de dias seguidos, lembretes e qualquer aviso de dia sem marcar.

## Dados e sync

- Dois tipos novos de registro, sincronizados como as categorias:
  - `habit`: `name`, `color` (obrigatórios), `position`;
  - `habit_mark`: `habitId`, `date` (obrigatórios).
- Uma marcação tem id derivado de (hábito, data), então marcar o mesmo dia em dois aparelhos dá no mesmo registro. Desmarcar é um tombstone; marcar de novo revive o mesmo id.
- A API precisa aceitar os dois tipos. **Ela tem que ir pro ar antes do app novo**: um push recusado hoje não é reenviado, então marcações feitas antes do deploy se perderiam no servidor.
- Migração do banco só aditiva (v12).

## Restrições

- UI em português informal, código em inglês.
- Offline primeiro.
