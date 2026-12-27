package de.teamlapen.vampirism.client.compat.viewer;

/** Stable container origin for optional viewer click areas, including shifted recipe books. */
public interface RecipeAreaScreen {
    int viewerLeft();
    int viewerTop();
    default boolean viewerAreaVisible(){return true;}
}
