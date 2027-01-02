import {
  createUuidV7,
  type MatchSide,
  type SimulatorTable,
  type TableCommand,
  type TableCommandPublisher,
} from '@domain/simulator'
import type { TournamentMatch } from '@domain/tournament/TournamentRepository'

export interface TableCommandUseCase {
  connect(): Promise<void>
  startMatch(
    table: SimulatorTable,
    tournamentMatch?: Pick<TournamentMatch, 'id' | 'sides'>,
  ): Promise<TableCommand>
  scoreGoal(table: SimulatorTable, side: MatchSide): Promise<TableCommand>
  cancelMatch(table: SimulatorTable): Promise<TableCommand>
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
    startMatch: (table, tournamentMatch) => send(table, {
      commandId: createUuidV7(),
      type: 'StartMatch',
      source: 'EMULATED',
      payload: {
        gameTypeId: table.gameType.id,
        ...(tournamentMatch ? { tournamentMatchId: tournamentMatch.id } : {}),
        mode: table.gameType.mode,
        pointsToWin: table.gameType.pointsToWin,
        sides: (['RED', 'BLUE'] as const).map((side) => {
          const participant = tournamentMatch?.sides.find((item) => item.side === side)
          return {
            side,
            ...(participant?.participantId ? { participantId: participant.participantId } : {}),
            ...(participant?.displayName ? { displayName: participant.displayName } : {}),
          }
        }),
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
  }
}
