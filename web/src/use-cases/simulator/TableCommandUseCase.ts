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
}

// The console only asks: the hub owns the match, counts the score and ends it at pointsToWin.
export function createTableCommandUseCase(publisher: TableCommandPublisher): TableCommandUseCase {
  async function send(table: SimulatorTable, command: TableCommand) {
    await publisher.send(table.venue.id, table.table.id, command)
    return command
  }

  return {
    connect: () => publisher.connect(),
    // shortcut: anonymous match with the game type defaults; add participants and
    // tournament match here when the operator must pick them in this view.
    startMatch: (table) => send(table, {
      commandId: createUuidV7(),
      type: 'StartMatch',
      source: 'BUTTON',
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
      source: 'BUTTON',
      payload: { side },
    }),
    cancelMatch: (table) => send(table, {
      commandId: createUuidV7(),
      type: 'EndMatch',
      source: 'BUTTON',
      payload: { reason: 'CANCELLED' },
    }),
  }
}
