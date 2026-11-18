<?php

namespace App\Filament\Resources;

use App\Filament\Resources\PedidoResource\Pages;
use App\Models\Pedido;
use Filament\Forms;
use Filament\Forms\Form;
use Filament\Notifications\Notification;
use Filament\Resources\Resource;
use Filament\Tables;
use Filament\Tables\Table;
use Illuminate\Database\Eloquent\Builder;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Str;
use App\Events\PedidoAprobado;
use App\Support\Eventos;
use App\Events\PedidoRechazado;

class PedidoResource extends Resource
{
    protected static ?string $navigationGroup = 'Operaciones del día';
    protected static ?int $navigationSort = 1;

    protected static ?string $model = Pedido::class;

    protected static ?string $slug = 'caja-validacion';

    protected static ?string $navigationIcon = 'heroicon-o-banknotes';

    protected static ?string $navigationLabel = 'Caja / Validación';

    protected static ?string $pluralModelLabel = 'Pedidos en caja';

    public static function getNavigationLabel(): string
    {
        return 'Caja / Validación';
    }

    public static function getPluralModelLabel(): string
    {
        return 'Pedidos en caja';
    }

    public static function getNavigationBadge(): ?string
    {
        $pendientes = static::getModel()::query()
            ->where('estado', 'pendiente_validacion')
            ->count();

        return $pendientes > 0 ? (string) $pendientes : null;
    }

    public static function getNavigationBadgeColor(): ?string
    {
        return 'warning';
    }

    public static function getEloquentQuery(): Builder
    {
        return parent::getEloquentQuery()
            ->where('estado', 'pendiente_validacion');
    }

    public static function form(Form $form): Form
    {
        return $form
            ->schema([
                Forms\Components\Select::make('cliente_id')
                    ->relationship('cliente', 'nombre_completo')
                    ->disabled(),
                Forms\Components\TextInput::make('total')
                    ->prefix('$')
                    ->disabled(),
                Forms\Components\Select::make('metodo_entrega')
                    ->options([
                        'retiro' => 'Retiro',
                        'delivery' => 'Delivery',
                    ])
                    ->disabled(),
                Forms\Components\Textarea::make('punto_encuentro')
                    ->disabled()
                    ->columnSpanFull(),
            ]);
    }

    public static function table(Table $table): Table
    {
        return $table
            ->poll('10s')
            ->modifyQueryUsing(fn (Builder $query) => $query->with(['cliente', 'detalles.producto']))
            ->columns([
                // Numero, modalidad y fecha dejan de ser columnas propias y
                // bajan a una linea pequena bajo el nombre: eran tres columnas
                // para tres datos cortos, y entre las tres obligaban a
                // desplazar la tabla a la derecha todo el dia. Siguen en el
                // selector de columnas por si hace falta ORDENAR por ellas.
                Tables\Columns\TextColumn::make('id')
                    ->label('# Pedido')
                    ->sortable()
                    ->toggleable(isToggledHiddenByDefault: true),
                Tables\Columns\TextColumn::make('cliente.nombre_completo')
                    ->label('Cliente')
                    ->weight('medium')
                    ->description(fn (Pedido $record): string => '#' . $record->id
                        . '  ·  ' . ucfirst($record->metodo_entrega)
                        . '  ·  ' . $record->created_at?->format('d/m/Y H:i'))
                    ->searchable()
                    ->toggleable(),
                Tables\Columns\TextColumn::make('productos_solicitados')
                    ->label('Productos solicitados')
                    ->getStateUsing(fn (Pedido $record): array => $record->detalles
                        ->map(function ($detalle): string {
                            $cantidad = (int) $detalle->cantidad;
                            $nombre = $detalle->producto?->nombre ?? 'Producto no disponible';

                            return "{$cantidad}x {$nombre}";
                        })
                        ->all())
                    ->listWithLineBreaks()
                    ->bulleted()
                    ->searchable(false)
                    ->toggleable(),
                Tables\Columns\TextColumn::make('total')
                    ->money('USD')
                    ->sortable()
                    ->toggleable(),
                Tables\Columns\TextColumn::make('metodo_entrega')
                    ->badge()
                    ->toggleable(isToggledHiddenByDefault: true),
                // Una miniatura de 80 px de una captura de transferencia es
                // ILEGIBLE: no se lee el monto, que es justo lo que hay que
                // comparar con el total para aprobar. Al pulsarla se abre a
                // tamano completo, asi que la decision se toma sin salir de la
                // lista y sin abrir el detalle de cada pedido.
                Tables\Columns\ImageColumn::make('comprobante_pago_url')
                    ->label('Comprobante')
                    ->disk('public')
                    ->size(90)
                    ->action(
                        Tables\Actions\Action::make('ver_comprobante')
                            ->modalHeading('Comprobante de pago')
                            ->modalContent(fn (Pedido $record) => new \Illuminate\Support\HtmlString(
                                $record->comprobante_pago_url
                                    ? '<img src="' . e(\Illuminate\Support\Facades\Storage::disk('public')->url($record->comprobante_pago_url)) . '" alt="Comprobante de pago" style="width:100%;height:auto;border-radius:0.5rem;">'
                                    : '<p class="p-4">Este pedido no tiene comprobante.</p>'
                            ))
                            ->modalSubmitAction(false)
                            ->modalCancelActionLabel('Cerrar')
                    )
                    ->toggleable(),
                Tables\Columns\TextColumn::make('created_at')
                    ->label('Fecha')
                    ->dateTime('d/m/Y H:i')
                    ->sortable()
                    ->toggleable(isToggledHiddenByDefault: true),
            ])
            ->filters([
                //
            ])
            ->actions([
                Tables\Actions\Action::make('aprobar')
                    ->label('Aprobar')
                    ->icon('heroicon-o-check-circle')
                    ->color('success')
                    ->requiresConfirmation()
                    ->modalDescription('Esta acción generará el código QR y reducirá el stock. ¿Confirmas?')
                    ->visible(fn (Pedido $record): bool => $record->estado === 'pendiente_validacion')
                    ->action(function (Pedido $record) {
                        \App\Services\PedidoAprobacionService::aprobar($record);

                        Notification::make()->title('Pedido aprobado')->success()->send();
                    }),

                Tables\Actions\Action::make('rechazar')
                    ->label('Rechazar')
                    ->icon('heroicon-o-x-circle')
                    ->color('danger')
                    ->requiresConfirmation()
                    ->visible(fn (Pedido $record): bool => $record->estado === 'pendiente_validacion')
                    ->action(function (Pedido $record) {
                        $record->update(['estado' => 'rechazado']);

                        // Disparar evento para badges admin en tiempo real.
                        //
                        // emitirAOtros y no emitir: este evento va a
                        // admin.pedidos, donde el navegador del propio admin
                        // esta suscrito, y acaba de pulsar el boton, asi que
                        // no necesita que se lo cuenten. Sin toOthers su
                        // pantalla se recargaria por su propia accion.
                        // Los eventos que solo van a usuario.{id} no necesitan
                        // esto: el admin no esta suscrito a ese canal, asi que
                        // ahi toOthers no excluiria a nadie.
                        Eventos::emitirAOtros(new PedidoRechazado($record->fresh()));

                        Notification::make()->title('Pedido rechazado')->warning()->send();
                    }),
                    Tables\Actions\Action::make('ver_detalle')
                        ->label('Ver detalle')
                        ->icon('heroicon-o-eye')
                        ->color('gray')
                        ->modalContent(fn (Pedido $record) => view(
                            'filament.modals.detalle-pedido',
                            ['pedido' => $record->load(['cliente', 'repartidor', 'detalles.producto'])]
                        ))
                        ->modalSubmitAction(false)
                        ->modalCancelActionLabel('Cerrar'),
            ])
            ->recordAction('ver_detalle')
            ->bulkActions([
                //
            ])
            ->defaultSort('created_at', 'desc');
    }

    public static function getPages(): array
    {
        return [
            'index' => Pages\ListPedidos::route('/'),
            'edit' => Pages\EditPedido::route('/{record}/edit'),
        ];
    }
}
