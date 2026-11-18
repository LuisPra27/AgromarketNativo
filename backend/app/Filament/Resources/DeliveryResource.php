<?php

namespace App\Filament\Resources;

use App\Filament\Resources\DeliveryResource\Pages;
use App\Models\Pedido;
use Filament\Forms\Form;
use Filament\Resources\Resource;
use Filament\Tables;
use Filament\Tables\Table;
use Illuminate\Database\Eloquent\Builder;
use Filament\Forms;
use Filament\Notifications\Notification;

class DeliveryResource extends Resource
{
    protected static ?string $navigationGroup = 'Operaciones del día';
    protected static ?int $navigationSort = 3;

    protected static ?string $model = Pedido::class;

    protected static ?string $navigationIcon = 'heroicon-o-truck';

    protected static ?string $navigationLabel = 'Delivery';

    protected static ?string $pluralModelLabel = 'Pedidos en delivery';

    protected static ?string $slug = 'delivery';

    public static function getNavigationLabel(): string
    {
        return 'Delivery';
    }

    public static function getPluralModelLabel(): string
    {
        return 'Pedidos en delivery';
    }

    public static function getNavigationBadge(): ?string
    {
        $count = static::getModel()::where('metodo_entrega', 'delivery')
            ->whereIn('estado', ['listo_para_delivery', 'en_camino'])
            ->count();
        return $count > 0 ? (string) $count : null;
    }

    public static function getNavigationBadgeColor(): ?string
    {
        return 'warning';
    }

    public static function getEloquentQuery(): Builder
    {
        return parent::getEloquentQuery()
            ->where('metodo_entrega', 'delivery')
            ->whereIn('estado', ['listo_para_delivery', 'en_camino'])
            ->with(['cliente', 'repartidor', 'detalles.producto']);
    }

    public static function form(Form $form): Form
    {
        return $form->schema([]);
    }

    public static function table(Table $table): Table
    {
        return $table
            ->poll('10s')
            ->columns([
                Tables\Columns\TextColumn::make('id')
                    ->label('# Pedido')
                    ->sortable()
                    ->toggleable(isToggledHiddenByDefault: true),
                Tables\Columns\TextColumn::make('estado')
                    ->badge()
                    // Sin esto se muestra el valor crudo de la base, con
                    // guiones bajos ("listo_para_delivery"). Ademas de feo,
                    // era la etiqueta mas ancha de la tabla.
                    ->formatStateUsing(fn (string $state): string => match ($state) {
                        'listo_para_delivery' => 'Listo',
                        'en_camino'           => 'En camino',
                        'entregado'           => 'Entregado',
                        default               => ucfirst(str_replace('_', ' ', $state)),
                    })
                    ->color(fn (string $state): string => match ($state) {
                        'listo_para_delivery' => 'warning',
                        'en_camino'           => 'info',
                        'entregado'           => 'success',
                        default               => 'gray',
                    })
                    ->toggleable(),
                Tables\Columns\TextColumn::make('cliente.nombre_completo')
                    ->label('Cliente')
                    ->weight('medium')
                    ->description(fn (Pedido $record): string => '#' . $record->id
                        . '  ·  $' . number_format((float) $record->total, 2))
                    ->searchable()
                    ->toggleable(),
                Tables\Columns\TextColumn::make('punto_encuentro')
                    ->label('📍 Destino')
                    ->placeholder('No especificado')
                    ->wrap()
                    ->limit(28)
                    ->toggleable(),
                Tables\Columns\TextColumn::make('repartidor.nombre_completo')
                    ->label('🛵 Repartidor')
                    // "Esperando repartidor..." fijaba el ancho minimo de esta
                    // columna en cada fila sin asignar, y entre eso y el resto
                    // la tabla se pasaba de la pantalla.
                    ->placeholder('Sin asignar')
                    ->color(fn ($state) => $state ? 'success' : 'gray')
                    ->toggleable(),
                // El total baja a la linea pequena del cliente: en esta
                // pantalla no se decide nada con el, ya se cobro.
                Tables\Columns\TextColumn::make('total')
                    ->money('USD')
                    ->toggleable(isToggledHiddenByDefault: true),
                // Salta a la vista en la tabla: sin esto el administrador solo
                // se enteraria de la solicitud abriendo el pedido.
                Tables\Columns\TextColumn::make('devolucion_motivo')
                    ->label('↩️ Devolución')
                    ->placeholder('—')
                    ->color('danger')
                    ->wrap()
                    ->limit(30)
                    ->toggleable(),
            ])
            ->filters([
                Tables\Filters\SelectFilter::make('estado')
                    ->options([
                        'listo_para_delivery' => '📦 Esperando repartidor',
                        'en_camino'           => '🛵 En camino',
                        'entregado'           => '✅ Entregado',
                    ]),
            ])
            ->actions([
                Tables\Actions\Action::make('asignar_repartidor')
                    ->label('Asignar repartidor')
                    ->icon('heroicon-o-user-plus')
                    ->color('warning')
                    ->visible(fn (Pedido $record): bool => is_null($record->repartidor_id))
                    ->form([
                        Forms\Components\Select::make('repartidor_id')
                            ->label('Repartidor')
                            ->options(function () {
                                return \App\Models\Usuario::where('estado_repartidor', 'aprobado')
                                    ->pluck('nombre_completo', 'id');
                            })
                            ->required()
                            ->searchable(),
                    ])
                    ->action(function (Pedido $record, array $data) {
                        $record->update([
                            'repartidor_id' => $data['repartidor_id'],
                            'estado'        => 'en_camino',
                        ]);

                        Notification::make()
                            ->title('Repartidor asignado')
                            ->success()
                            ->send();
                    }),
                Tables\Actions\Action::make('aceptar_devolucion')
                    ->label('Aceptar devolución')
                    ->icon('heroicon-o-arrow-uturn-left')
                    ->color('danger')
                    ->requiresConfirmation()
                    ->modalHeading('Aceptar la devolución del viaje')
                    ->modalDescription(fn (Pedido $record): string =>
                        'Motivo del repartidor: ' . ($record->devolucion_motivo ?? '—') .
                        ' — Confirma solo cuando tengas el pedido de vuelta en el local. ' .
                        'Volverá a aparecer en el tablero para que otro repartidor lo tome.')
                    ->modalSubmitActionLabel('Sí, recibí el pedido')
                    ->visible(fn (Pedido $record): bool => $record->devolucion_solicitada_en !== null)
                    ->action(function (Pedido $record) {
                        \Illuminate\Support\Facades\DB::transaction(function () use ($record) {
                            $record->update([
                                'estado'                   => 'listo_para_delivery',
                                'repartidor_id'            => null,
                                'devolucion_motivo'        => null,
                                'devolucion_solicitada_en' => null,
                            ]);
                        });

                        // El mismo evento que usa el paso preparando ->
                        // listo_para_delivery, asi que los tableros de los
                        // repartidores lo ven reaparecer sin recargar.
                        \App\Support\Eventos::emitir(
                            new \App\Events\PedidoListoParaDelivery($record->fresh())
                        );

                        // Al CLIENTE se le avisa aqui y NO cuando el repartidor
                        // manda la solicitud: hasta este momento no habia nada
                        // decidido, y una notificacion por algo que el
                        // administrador puede rechazar un minuto despues solo
                        // preocupa sin motivo.
                        \App\Services\FcmPushService::enviar(
                            [$record->cliente->fcm_token],
                            'Tu pedido se está reasignando',
                            'El repartidor no pudo completar la entrega. Estamos asignando otro.',
                            ['tipo' => 'pedido_reasignado', 'pedido_id' => $record->id]
                        );

                        Notification::make()
                            ->title('Pedido devuelto al tablero')
                            ->success()
                            ->send();
                    }),
                Tables\Actions\Action::make('rechazar_devolucion')
                    ->label('Rechazar devolución')
                    ->icon('heroicon-o-x-mark')
                    ->color('gray')
                    ->requiresConfirmation()
                    ->modalHeading('Rechazar la devolución')
                    ->modalDescription('El viaje seguirá a nombre del mismo repartidor y la solicitud desaparecerá.')
                    ->modalSubmitActionLabel('Sí, rechazar')
                    ->visible(fn (Pedido $record): bool => $record->devolucion_solicitada_en !== null)
                    ->action(function (Pedido $record) {
                        $record->update([
                            'devolucion_motivo'        => null,
                            'devolucion_solicitada_en' => null,
                        ]);

                        // El pedido nunca dejo de estar en camino, asi que el
                        // tipo 'pedido_en_camino' es literalmente cierto y ya
                        // lleva al seguimiento. Al cliente le desaparece la
                        // etiqueta de atrasado, y esto se lo explica.
                        \App\Services\FcmPushService::enviar(
                            [$record->cliente->fcm_token],
                            'Tu pedido sigue en camino',
                            'El repartidor continúa con tu entrega.',
                            ['tipo' => 'pedido_en_camino', 'pedido_id' => $record->id]
                        );

                        Notification::make()
                            ->title('Solicitud rechazada')
                            ->warning()
                            ->send();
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
            ->bulkActions([])
            ->defaultSort('updated_at', 'desc');
    }

    public static function getPages(): array
    {
        return [
            'index' => Pages\ListDeliveries::route('/'),
        ];
    }

    public static function canCreate(): bool
    {
        return false;
    }
}
