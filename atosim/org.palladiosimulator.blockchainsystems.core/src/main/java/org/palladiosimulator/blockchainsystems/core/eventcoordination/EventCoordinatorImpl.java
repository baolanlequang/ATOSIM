package org.palladiosimulator.blockchainsystems.core.eventcoordination;

import org.palladiosimulator.blockchainsystems.core.common.abstractions.Event;
import org.palladiosimulator.blockchainsystems.core.common.abstractions.EventCoordinator;
import org.palladiosimulator.blockchainsystems.core.common.abstractions.EventDispatchable;
import org.palladiosimulator.blockchainsystems.core.common.abstractions.SystemClockControl;
import org.palladiosimulator.blockchainsystems.core.block.BlockValidationFinishedEvent;
import org.palladiosimulator.blockchainsystems.core.block.BlockValidationStartedEvent;
import org.palladiosimulator.blockchainsystems.core.network.MessageReceivedEvent;
import org.palladiosimulator.blockchainsystems.core.network.MessageSentEvent;
import org.palladiosimulator.blockchainsystems.core.network.P2PLinkMessageFrame;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.TreeMap;

public class EventCoordinatorImpl implements EventCoordinator {

    private final SystemClockControl _clock;
    private final TerminationCondition _terminationCondition;
    private final TreeMap<Long, EffectsTimeSlice> _eventTimeSlices = new TreeMap<>();
    private final HashMap<EventDispatchable, LinkedHashSet<Event>> _eventsPerOrigin = new HashMap<>();

    public EventCoordinatorImpl(SystemClockControl clock, TerminationCondition terminationCondition) {
        _clock = clock;
        _terminationCondition = terminationCondition;
    }

    public void processEvents() {
        // AK_v2 B.1: the termination condition is asked after each slice and before the clock advances, so
        // it is also asked once after the queue has emptied (e.g. at the end of a freeze-and-drain, when no
        // mining event is pending any more). Asking it before advancing matters: the monitor suspends,
        // resumes and restarts mining from inside shouldTerminate(), and those must act at the time of the
        // last processed slice. With the clock already at the next slice, a restart would draw the next
        // interval from that later time (mining time lost) and could not cancel a mining event due exactly
        // then (cancelEventsFor skips events due now), so that block would be dropped as stale.
        if (_terminationCondition.shouldTerminate()) return;
        while (hasUnprocessedEvents()) {
            processCurrentSlice();
            purgeProcessedSlices();
            if (_terminationCondition.shouldTerminate()) return;
            advanceCurrentTime();
        }
    }

    private boolean hasUnprocessedEvents() {
        return !_eventTimeSlices.isEmpty();
    }

    private void purgeProcessedSlices() {
        if (_eventTimeSlices.isEmpty()) return;

        Long firstTimestamp = _eventTimeSlices.firstKey();
        while (firstTimestamp != null && firstTimestamp <= _clock.getCurrentTime()) {
            removeEventsAt(firstTimestamp);
            if (_eventTimeSlices.isEmpty()) break;
            firstTimestamp = _eventTimeSlices.firstKey();
        }
    }

    private void removeEventsAt(long timestamp) {
        EffectsTimeSlice eventTimeSlice = _eventTimeSlices.get(timestamp);
        if (eventTimeSlice != null) {
            for (Event event : eventTimeSlice.getEvents()) {
                LinkedHashSet<Event> events = _eventsPerOrigin.get(event.getOrigin());
                if (events != null) events.remove(event);
            }
            _eventTimeSlices.remove(_clock.getCurrentTime());
        }
    }

    private void processCurrentSlice() {
        long eventOccurrenceTime = _clock.getCurrentTime();
        EffectsTimeSlice currentSlice = _eventTimeSlices.get(eventOccurrenceTime);
        if (currentSlice == null) return;

        for (Event event : currentSlice.getEvents()) {
            dispatchEvent(event);
        }
    }

    private void advanceCurrentTime() {
        if (_eventTimeSlices.isEmpty()) return;
        long nextEventTime = _eventTimeSlices.firstKey();
        _clock.progressClockTo(nextEventTime);
    }

    @Override
    public void raiseEvent(Event event) {
        if (event.getOccurrenceTime() > _clock.getCurrentTime()) {
            scheduleEvent(event);
        } else if (event.getOccurrenceTime() == _clock.getCurrentTime()) {
            dispatchEvent(event);
        }
    }

    private void scheduleEvent(Event event) {
        long eventOccurrenceTime = event.getOccurrenceTime();
        EffectsTimeSlice timeSlice = _eventTimeSlices.computeIfAbsent(
                eventOccurrenceTime, EffectsTimeSlice::new);
        timeSlice.addEvent(event);

        _eventsPerOrigin.computeIfAbsent(event.getOrigin(), k -> new LinkedHashSet<>())
                .add(event);
    }

    @Override
    public void cancelEventsFor(EventDispatchable eventOrigin) {
        LinkedHashSet<Event> events = _eventsPerOrigin.get(eventOrigin);
        if (events != null && !events.isEmpty()) {
            for (Event event : events) {
                if (event.getOccurrenceTime() <= _clock.getCurrentTime()) continue;
                EffectsTimeSlice slice = _eventTimeSlices.get(event.getOccurrenceTime());
                if (slice != null) slice.removeEvent(event);
            }
            events.clear();
        }
    }

    private void dispatchEvent(Event event) {
        event.getOrigin().dispatchEvent(event);
    }

    /** Current simulated time of this round's clock. */
    public long getCurrentTime() {
        return _clock.getCurrentTime();
    }

    /**
     * AK_v2 B.1: true iff a queued event still carries block work: a block gossip message (INV, GETDATA
     * or the block itself) in transmission, or a block validation that has not finished. Called between
     * time slices, when every queued slice is still unprocessed. Linear in the queue length.
     */
    public boolean hasPendingBlockWork() {
        for (EffectsTimeSlice slice : _eventTimeSlices.values()) {
            for (Event event : slice.getEvents()) {
                if (isBlockWork(event)) return true;
            }
        }
        return false;
    }

    private static boolean isBlockWork(Event event) {
        String type = event.getEventType();
        if (BlockValidationStartedEvent.EVENT_TYPE.equals(type) || BlockValidationFinishedEvent.EVENT_TYPE.equals(type)) return true;
        P2PLinkMessageFrame frame = null;
        if (event instanceof MessageSentEvent sent) frame = sent.getMessage();
        else if (event instanceof MessageReceivedEvent received) frame = received.getMessage();
        if (frame == null || frame.getContent() == null) return false;
        String contentType = frame.getContent().getContentType();
        return contentType != null && contentType.startsWith("BLOCK_");
    }

    /**
     * AK_v2 item C: number of queued events of this origin due after the current time (events due now
     * cannot be cancelled any more and are ignored by their origin when stale).
     */
    public int countFutureEvents(EventDispatchable origin) {
        LinkedHashSet<Event> events = _eventsPerOrigin.get(origin);
        if (events == null) return 0;
        int n = 0;
        long now = _clock.getCurrentTime();
        for (Event event : events) if (event.getOccurrenceTime() > now) n++;
        return n;
    }
}
