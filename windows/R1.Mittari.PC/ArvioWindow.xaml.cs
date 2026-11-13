using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Media;

namespace R1.PC;

/// <summary>
/// Arvio ja diagnoosi erillisenä ikkunana.
/// </summary>
/// <remarks>
/// Ikkuna näyttää koko havainnon tekstin, viitearvon ja korjausehdotuksen.
/// Samalla tavalla kuin laskentatulokset: otsikkoriviä voi vetää ja
/// näkyvyyttä voi säätää, jottei popup peitä mittaustyöpöytää.
/// </remarks>
public partial class ArvioWindow : Window {
    public ArvioWindow() { InitializeComponent(); }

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
