package kr.playcity.imagetiles.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;

class VirtualMapIdPoolTest {
    @Test
    void allocatesDescendingAndSkipsReservedOrPhysicalIds() {
        VirtualMapIdPool pool = new VirtualMapIdPool(
                10,
                15,
                Collections.singleton(Integer.valueOf(14))
        );

        List<Integer> allocated = pool.allocate(3, value -> value == 13);

        assertEquals(Arrays.asList(15, 12, 11), allocated);
        assertTrue(pool.contains(14));
        assertTrue(pool.contains(12));
        assertEquals(4, pool.size());
    }

    @Test
    void rollsBackWhenRangeCannotSatisfyWholeRequest() {
        VirtualMapIdPool pool = new VirtualMapIdPool(1, 2, Collections.<Integer>emptyList());

        assertThrows(IllegalStateException.class, () -> pool.allocate(3, value -> false));

        assertEquals(0, pool.size());
        assertEquals(Arrays.asList(2, 1), pool.allocate(2, value -> false));
    }

    @Test
    void releasedIdsAreNoLongerReservedButAreNotReusedInSession() {
        VirtualMapIdPool pool = new VirtualMapIdPool(1, 4, Collections.<Integer>emptyList());
        List<Integer> first = pool.allocate(1, value -> false);

        pool.release(first);
        List<Integer> second = pool.allocate(1, value -> false);

        assertFalse(pool.contains(4));
        assertEquals(Collections.singletonList(3), second);
    }

    @Test
    void rejectsDuplicateInitialReservations() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new VirtualMapIdPool(1, 5, Arrays.asList(3, 3))
        );
    }

    @Test
    void preservesExistingIdsFromAnOlderAllocationRange() {
        VirtualMapIdPool pool = new VirtualMapIdPool(100, 110, Collections.singleton(7));

        assertTrue(pool.contains(7));
        assertTrue(pool.blocksExternalAllocation(7));
        assertTrue(pool.blocksExternalAllocation(105));
        assertFalse(pool.blocksExternalAllocation(99));
        assertEquals(Collections.singletonList(110), pool.allocate(1, value -> false));
    }
}
