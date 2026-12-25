package cz.bliksoft.javautils.context;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

import cz.bliksoft.javautils.context.holders.SingleContextHolder;

/** An empty holder hides nothing: the search goes on to the next children. */
class ContextHolderTest {

	interface Marker {
	}

	@Test
	void anEmptyHolderFindsNothingAndTheNextChildIsSearched() {
		Marker value = new Marker() {
		};
		Context parent = new Context("parent");
		SingleContextHolder holder = new SingleContextHolder("holder");
		Context own = new Context("own");
		own.addValue(value);
		parent.addContext(holder);
		parent.addContext(own);

		assertFalse(holder.getValue(Marker.class).isValid());
		assertSame(value, parent.getValue(Marker.class).getResult());
	}

	@Test
	void aListenerAboveSeesTheValueBehindAnEmptyHolder() {
		Marker value = new Marker() {
		};
		Context root = new Context("root");
		Object[] seen = new Object[1];
		root.addContextListener(new AbstractContextListener<Marker>(Marker.class, "test") {
			@Override
			public void fired(ContextChangedEvent<Marker> event) {
				seen[0] = event.getNewValue();
			}
		});
		Context pushed = new Context("pushed");
		pushed.addContext(new SingleContextHolder("holder"));
		Context own = new Context("own");
		own.addValue(value);
		pushed.addContext(own);
		root.addContext(pushed);
		assertSame(value, seen[0]);
	}

	@Test
	void aHolderCannotHoldItself() {
		SingleContextHolder holder = new SingleContextHolder("holder");
		assertThrows(IllegalArgumentException.class, () -> holder.replaceContext(holder));
	}
}
