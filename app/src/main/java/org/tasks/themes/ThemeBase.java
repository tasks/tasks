package org.tasks.themes;

import static org.tasks.extensions.Context.INSTANCE;

import android.app.Activity;
import android.content.Intent;
import static org.tasks.themes.TasksThemeKt.SETTINGS_SURFACE_DARK;
import static org.tasks.themes.TasksThemeKt.SETTINGS_SURFACE_LIGHT;

import android.os.Parcel;
import android.os.Parcelable;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatDelegate;

import org.tasks.R;
import org.tasks.billing.Inventory;
import org.tasks.preferences.Preferences;

public class ThemeBase implements Parcelable {

  public static final String EXTRA_THEME_OVERRIDE = "extra_theme_override";
  public static final int DEFAULT_BASE_THEME = 5;
  public static final Parcelable.Creator<ThemeBase> CREATOR =
      new Parcelable.Creator<>() {
        @Override
        public ThemeBase createFromParcel(Parcel source) {
          return new ThemeBase(source);
        }

        @Override
        public ThemeBase[] newArray(int size) {
          return new ThemeBase[size];
        }
      };
  private static final int[] NIGHT_MODE =
      new int[] {
        AppCompatDelegate.MODE_NIGHT_NO,
        AppCompatDelegate.MODE_NIGHT_YES,
        AppCompatDelegate.MODE_NIGHT_YES,
        AppCompatDelegate.MODE_NIGHT_YES,
        AppCompatDelegate.MODE_NIGHT_AUTO_TIME,
        AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
      };
  private static final int[] THEMES =
      new int[] {
        R.style.Tasks,
        R.style.ThemeBlack,
        R.style.Tasks,
        R.style.Wallpaper,
        R.style.Tasks,
        R.style.Tasks
      };
  private final int index;

  public static ThemeBase getThemeBase(
      Preferences preferences, Inventory inventory, @Nullable Intent intent) {
    return getThemeBase(preferences.getThemeBase(), inventory, intent);
  }

  public static ThemeBase getThemeBase(
      int index, Inventory inventory, @Nullable Intent intent) {
    if (intent != null && intent.hasExtra(EXTRA_THEME_OVERRIDE)) {
      return new ThemeBase(intent.getIntExtra(EXTRA_THEME_OVERRIDE, ThemeBase.DEFAULT_BASE_THEME));
    }
    ThemeBase themeBase = new ThemeBase(index);
    return themeBase.isFree() || inventory.purchasedThemes()
        ? themeBase
        : new ThemeBase(ThemeBase.DEFAULT_BASE_THEME);
  }

  public ThemeBase(int index) {
    this.index = index;
  }

  private ThemeBase(Parcel source) {
    index = source.readInt();
  }

  public boolean isFree() {
    return BaseTheme.INSTANCE.isFree(index);
  }

  public int getIndex() {
    return index;
  }

  public boolean isDarkTheme(Activity activity) {
    return index == 4 || index == 5 ? INSTANCE.isNightMode(activity) : index > 0;
  }

  public int getSettingsSurfaceColor(Activity activity) {
    return isDarkTheme(activity) ? SETTINGS_SURFACE_DARK : SETTINGS_SURFACE_LIGHT;
  }

  public void set(Activity activity) {
    activity.setTheme(THEMES[index]);
  }

  public void setDefaultNightMode() {
    AppCompatDelegate.setDefaultNightMode(NIGHT_MODE[index]);
  }

  @Override
  public int describeContents() {
    return 0;
  }

  @Override
  public void writeToParcel(Parcel dest, int flags) {
    dest.writeInt(index);
  }
}
