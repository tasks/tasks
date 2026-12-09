package org.tasks.preferences.beast;

import android.content.Context;
import android.content.res.Resources;
import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.RecyclerView;

import org.tasks.R;
import org.tasks.databinding.PreferenceDraggableRowBinding;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;

public class BeastModeRecyclerAdapter extends RecyclerView.Adapter<BeastModeViewHolder> {

  private final List<String> items = new ArrayList<>();
  private final HashMap<String, String> prefsToDescriptions = new HashMap<>();
  private final ItemTouchHelper itemTouchHelper;

  public BeastModeRecyclerAdapter(Context context, List<String> items) {
    this.items.addAll(items);
    itemTouchHelper = new ItemTouchHelper(new ItemTouchHelperCallback());
    buildDescriptionMap(context.getResources());
  }

  public void applyToRecyclerView(RecyclerView recyclerView) {
    recyclerView.setAdapter(this);
    itemTouchHelper.attachToRecyclerView(recyclerView);
  }

  public List<String> getItems() {
    return items;
  }

  public void setItems(List<String> items) {
    this.items.clear();
    this.items.addAll(items);
    notifyDataSetChanged();
  }

  @Override
  public BeastModeViewHolder onCreateViewHolder(ViewGroup parent, int viewType) {
    return new BeastModeViewHolder(
            PreferenceDraggableRowBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false),
            itemTouchHelper
    );
  }

  @Override
  public void onBindViewHolder(final BeastModeViewHolder holder, int position) {
    String key = items.get(position);
    String value = prefsToDescriptions.get(key);
    holder.setText(value);
  }

  @Override
  public int getItemCount() {
    return items.size();
  }

  private void buildDescriptionMap(Resources r) {
    String[] keys = r.getStringArray(R.array.TEA_control_sets_prefs);
    String[] descriptions = r.getStringArray(R.array.TEA_control_sets_beast);
    String listKey = r.getString(R.string.TEA_ctrl_google_task_list);
    int d = 0;
    for (String key : keys) {
      if (key.equals(listKey)) {
        prefsToDescriptions.put(key, BeastModeStringsKt.listsLabel());
      } else if (d < descriptions.length) {
        prefsToDescriptions.put(key, descriptions[d++]);
      }
    }
  }

  private class ItemTouchHelperCallback extends ItemTouchHelper.Callback {

    @Override
    public boolean isItemViewSwipeEnabled() {
      return false;
    }

    @Override
    public int getMovementFlags(RecyclerView recyclerView, RecyclerView.ViewHolder viewHolder) {
      return makeMovementFlags(ItemTouchHelper.UP | ItemTouchHelper.DOWN, 0);
    }

    @Override
    public boolean onMove(
        RecyclerView recyclerView, RecyclerView.ViewHolder from, RecyclerView.ViewHolder to) {
      int fromPosition = from.getBindingAdapterPosition();
      int toPosition = to.getBindingAdapterPosition();
      Collections.swap(items, fromPosition, toPosition);
      notifyItemMoved(fromPosition, toPosition);
      return true;
    }

    @Override
    public void onSwiped(RecyclerView.ViewHolder viewHolder, int direction) {}
  }
}
