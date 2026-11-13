using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Media;

namespace R1.PC;

/// <summary>
/// Laskentatulokset erillisenä ikkunana.
/// </summary>
/// <remarks>
/// Tulokset näytetään omassa ikkunassaan, jottei ne vie kaavion tilaa eikä
/// mittaustyöpöydän näkymä hankirdu. Ikkunan otsikkoriviä voi vetää ja
/// näkyvyyttä voi säätää, jotta popup ei peitä mittaustyöpöytää.
/// </remarks>
public partial class LaskentaWindow : Window {
    public LaskentaWindow() { InitializeComponent(); }

    private void CloseClick(object sender, RoutedEventArgs e) => Close();

    /// <summary>
    /// Siirtää ikkunan hiirellä otsikkorivestä tarttumalla.
    /// </summary>
    private void DragBarMouseDown(object sender, MouseButtonEventArgs e) {
        // Sulkupainikkeen tai säädön painallus ei saa siirtää ikkunaa.
        if (IsButton(e.OriginalSource) || IsSlider(e.OriginalSource)) return;
        if (e.ButtonState == MouseButtonState.Pressed) DragMove();
    }

    /// <summary>
    /// Asettaa ikkunan näkyvyyden käyttäjän valitsemaan arvoon.
    /// </summary>
    private void OpacityChanged(object sender, RoutedPropertyChangedEventArgs<double> e) {
        if (e.NewValue > 0) Opacity = e.NewValue;
    }

    /// <summary>
    /// Kertoo, onko hiiren kohde painike tai painikkeen sisältö.
    /// </summary>
    private static bool IsButton(object? source) {
        var element = source as DependencyObject;
        while (element is not null) {
            if (element is Button) return true;
            element = VisualTreeHelper.GetParent(element);
        }
        return false;
    }

    /// <summary>
    /// Kertoo, onko hiiren kohteena näkyvyyden säädin.
    /// </summary>
    private static bool IsSlider(object? source) {
        var element = source as DependencyObject;
        while (element is not null) {
            if (element is Slider) return true;
            element = VisualTreeHelper.GetParent(element);
        }
        return false;
    }
}
