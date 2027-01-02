package com.connectedgames.match.application.port.in;

import java.util.Objects;

import com.connectedgames.match.domain.TableId;
import com.connectedgames.match.domain.seat.RefusalReason;
import com.connectedgames.match.domain.seat.SeatRequestId;

public sealed interface SeatReply {

    SeatRequestId commandId();

    TableId tableId();

    record Accepted(SeatRequestId commandId, TableId tableId) implements SeatReply {
        public Accepted {
            Objects.requireNonNull(commandId, "commandId");
            Objects.requireNonNull(tableId, "tableId");
        }
    }

    record Refused(SeatRequestId commandId, TableId tableId, RefusalReason reason) implements SeatReply {
        public Refused {
            Objects.requireNonNull(commandId, "commandId");
            Objects.requireNonNull(tableId, "tableId");
            Objects.requireNonNull(reason, "reason");
        }
    }
}
