package kr.playcity.imagetiles.display;

/** Pure visibility policy that prevents packet churn near the view boundary. */
public final class VisibilityHysteresis {
    private final double showDistanceSquared;
    private final double hideDistanceSquared;

    public VisibilityHysteresis(double showDistance, double hideDistance) {
        if (!Double.isFinite(showDistance) || showDistance <= 0.0D) {
            throw new IllegalArgumentException("show distance must be finite and positive");
        }
        if (!Double.isFinite(hideDistance) || hideDistance < showDistance) {
            throw new IllegalArgumentException("hide distance must be finite and at least the show distance");
        }
        this.showDistanceSquared = showDistance * showDistance;
        this.hideDistanceSquared = hideDistance * hideDistance;
    }

    public boolean shouldBeVisible(boolean currentlyVisible, double distanceSquared) {
        if (!Double.isFinite(distanceSquared) || distanceSquared < 0.0D) {
            return false;
        }
        return distanceSquared <= (currentlyVisible ? hideDistanceSquared : showDistanceSquared);
    }
}
