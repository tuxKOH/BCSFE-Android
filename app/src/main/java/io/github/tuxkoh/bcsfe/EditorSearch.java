package io.github.tuxkoh.bcsfe;

import android.content.res.Resources;
import java.util.HashMap;
import java.util.Map;

/** Menu paths only. No leaf callback is invoked by search. */
final class EditorSearch {
    private final Map<String,String[]> rows = new HashMap<>();
    private final Map<String,Runnable> menus = new HashMap<>();
    private final Resources resources;

    EditorSearch(Resources resources) { this.resources=resources; }

    void register(String path,int array,Runnable open) {
        if (array!=0) rows.put(path,resources.getStringArray(array));
        if (open!=null) menus.put(path,open);
    }

    void registerLabels(String path,String[] labels) { rows.put(path,labels); }

    void registerCat(String path,String name,Runnable open,Runnable talents) {
        menus.put(path,open);
        String[] actions = java.util.Arrays.copyOf(resources.getStringArray(R.array.cat_batch_actions),6);
        actions[5] = resources.getString(R.string.edit_cat_talents);
        rows.put(path,actions);
        menus.put(path+"-6",talents);
        catTitles.put(path,name);
    }

    private final Map<String,String> catTitles = new HashMap<>();

    String label(String path) {
        if (catTitles.containsKey(path)) return catTitles.get(path);
        int last=path.lastIndexOf('-');
        if (last<0) return null;
        String[] labels=rows.get(path.substring(0,last));
        if (labels==null) return null;
        try {
            int number=Integer.parseInt(path.substring(last+1));
            return number>0 && number<=labels.length ? labels[number-1] : null;
        } catch (NumberFormatException invalid) { return null; }
    }

    void open(EditorPages pages,String path,Runnable feature) {
        feature.run();
        int end=path.indexOf('-',path.indexOf('-')+1);
        while (end>=0) {
            String parent=path.substring(0,end);
            if (!pages.currentPath().equals(parent)) return;
            int next=path.indexOf('-',end+1);
            String child=next<0 ? path : path.substring(0,next);
            Runnable open=menus.get(child);
            if (open==null) {
                pages.highlightPath(child);
                return;
            }
            pages.select(child,open);
            end=next;
        }
    }
}
