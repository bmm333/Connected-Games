import {
  createUuidV7,
  type MatchSide,
  type SimulatorTable,
  type TableCommand,
  type TableCommandPublisher,
} from '@domain/simulator'

export interface TableCommandUseCase {
  connect(): Promise<void>
  startMatch(table: SimulatorTable): Promise<TableCommand>
  scoreGoal(table: SimulatorTable, side: MatchSide): Promise<TableCommand>
  cancelMatch(table: SimulatorTable): Promise<TableCommand>
  clearSeats(table: SimulatorTable): Promise<TableCommand>
}

// The console only asks: the hub owns the match, counts the score and ends it at pointsToWin.
// Source EMULATED: the hub drops a BUTTON goal that follows another within 2 s as a sensor bounce,
// while two quick clicks of the operator are two goals.
export function createTableCommandUseCase(publisher: TableCommandPublisher): TableCommandUseCase {
  async function send(table: SimulatorTable, command: TableCommand) {
    await publisher.send(table.venue.id, table.table.id, command)
    return command
  }

  return {
    connect: () => publisher.connect(),
    // shortcut: game type defaults, and the hub fills the sides with the seated players (ADR026);
    // add the tournament match here when the operator must pick it in this view.
    startMatch: (table) => send(table, {
      commandId: createUuidV7(),
      type: 'StartMatch',
      source: 'EMULATED',
      payload: {
        gameTypeId: table.gameType.id,
        mode: table.gameType.mode,
        pointsToWin: table.gameType.pointsToWin,
        sides: [{ side: 'RED' }, { side: 'BLUE' }],
      },
    }),
    scoreGoal: (table, side) => send(table, {
      commandId: createUuidV7(),
      type: 'ScoreGoal',
      source: 'EMULATED',
      payload: { side },
    }),
    cancelMatch: (table) => send(table, {
      commandId: createUuidV7(),
      type: 'EndMatch',
      source: 'EMULATED',
      payload: { reason: 'CANCELLED' },
    }),
    clearSeats: (table) => send(table, {
      commandId: createUuidV7(),
      type: 'ClearSeats',
      source: 'EMULATED',
      payload: {},
    }),
  }
}
