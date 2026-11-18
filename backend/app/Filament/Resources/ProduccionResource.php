<?php

namespace App\Filament\Resources;

use App\Filament\Resources\ProduccionResource\Pages;
use App\Models\Pedido;
use App\Models\Usuario;
use App\Services\FcmPushService;
use Filament\Forms;
use Filament\Forms\Form;
use Filament\Notifications\Notification;
use Filament\Resources\Resource;
use Filament\Tables;
use Filament\Tables\Table;
use Illuminate\Database\Eloquent\Builder;
use App\Events\PedidoListoParaDelivery;
use App\Support\Eventos;

class ProduccionResource extends Resource
{
    protected static ?string $model = Pedido::class;

    protected static ?string $slug = 'produccion';

    protected static ?string $navigationIcon = 'heroicon-o-cube-transparent';

    protected static ?string $navigationLabel = 'Producción';

    protected static ?string $pluralModelLabel = 'Pedidos en producción';

    protected static ?string $navigationGroup = 'Operaciones del día';

    protected static ?int $navigationSort = 2;

    public static function getNavigationBadge(): ?string
    {
        $count = static::getModel()::whereIn('estado', ['preparando'])->count();
        return $count > 0 ? (string) $count : null;
    }

    public static function getNavigationBadgeColor(): ?string
    {
        return 'warning';
    }

    public static function getNavigationLabel(): string
    {
        return 'Producción';
    }

    public static function getPluralModelLabel(): string
    {
        return 'Pedidos en producción';
    }

    public static function form(Form $form): Form
    {
        return $form
            ->schema([
                Forms\Components\Select::make('estado')
                    ->options([
                        'pendiente_validacion' => 'Pendiente validación',
                        'preparando' => 'Preparando',
                        'listo_para_delivery' => 'Listo para delivery',
                        'en_camino' => 'En camino',
                        'entregado' => 'Entregado',
                        'cancelado' => 'Cancelado',
                        'rechazado' => 'Rechazado',
                    ])
                    ->required(),
                Forms\Components\TextInput::make('total')
                    ->numeric()
                    ->prefix('$'),
                Forms\Components\Select::make('metodo_entrega')
                    ->options([
                        'retiro' => '🏪 Retiro',
                        'delivery' => '🛵 Delivery',
                    ])
                    ->required(),
            ]);
    }

    public static function table(Table $table): Table
    {
        return $table
            // Las otras dos pantallas del dia (Caja/Validacion y Delivery) ya
            // se refrescaban solas cada 10 s y esta no, siendo el paso de en
            // medio del mismo recorrido. Era una incoherencia, no una
            // decision.
            ->poll('10s')
            ->columns([
                Tables\Columns\TextColumn::make('id')
                    ->label('# Pedido')
                    ->sortable()
                    ->toggleable(isToggledHiddenByDefault: true),
                // La modalidad SE QUEDA como columna: decide como se prepara el
                // pedido y es lo primero que se mira aqui.
                Tables\Columns\TextColumn::make('metodo_entrega')
                    ->label('Modalidad')
                    ->badge()
                    ->formatStateUsing(fn (string $state): string => ucfirst($state))
                    ->color(fn (string $state): string => $state === 'delivery' ? 'warning' : 'info')
                    ->toggleable(),
                Tables\Columns\TextColumn::make('cliente.nombre_completo')
                    ->label('Cliente')
                    ->weight('medium')
                    ->description(fn (Pedido $record): string => '#' . $record->id
                        . '  ·  ' . $record->created_at?->format('H:i'))
                    ->searchable()
                    ->toggleable(),
                Tables\Columns\TextColumn::make('productos_solicitados')
                    ->label('Productos')
                    ->getStateUsing(fn (Pedido $record): array => $record->detalles
                        ->map(fn ($d): string => "{$d->cantidad}x {$d->producto?->nombre}")
                        ->all())
                    ->listWithLineBreaks()
                    ->bulleted()
                    ->toggleable(),
                // El punto de entrega no se usa para preparar: lo necesita el
                // repartidor, y para eso esta Delivery. Oculto por defecto,
                // a un clic en el selector de columnas.
                Tables\Columns\TextColumn::make('punto_encuentro')
                    ->label('Punto de entrega')
                    ->placeholder('Retiro en local')
                    ->limit(40)
                    ->toggleable(isToggledHiddenByDefault: true),
                Tables\Columns\TextColumn::make('total')
                    ->money('USD')
                    ->toggleable(),
                Tables\Columns\TextColumn::make('created_at')
                    ->label('Hora del pedido')
                    ->dateTime('H:i — d/m/Y')
                    ->sortable()
                    ->toggleable(isToggledHiddenByDefault: true),
            ])
            ->filters([
                Tables\Filters\SelectFilter::make('metodo_entrega')
                    ->label('Modalidad')
                    ->options([
                        'retiro'   => '🏪 Retiro',
                        'delivery' => '🛵 Delivery',
                    ]),
                Tables\Filters\SelectFilter::make('estado')
                    ->options([
                        'pendiente_validacion' => '⏳ Pendiente validación',
                        'preparando' => '📦 Preparando',
                        'listo_para_delivery' => '✅ Listo para delivery',
                        'en_camino' => '🛵 En camino',
                        'entregado' => '✅ Entregado',
                        'cancelado' => '❌ Cancelado',
                        'rechazado' => '🚫 Rechazado',
                    ]),
            ])
            ->actions([
                Tables\Actions\Action::make('listo')
                    ->label('Listo para entrega')
                    ->icon('heroicon-o-check-badge')
                    ->color('success')
                    ->requiresConfirmation()
                    ->modalDescription('¿El pedido está físicamente preparado y listo para ser retirado o entregado?')
                    ->visible(fn (Pedido $record): bool => $record->estado === 'preparando')
                    ->action(function (Pedido $record) {
                        $record->update(['estado' => 'listo_para_delivery']);

                        // Aviso a los repartidores de que hay un pedido listo
                        Eventos::emitirAOtros(new PedidoListoParaDelivery($record));

                        // Notificar por push solo si es delivery (retiro no necesita repartidor)
                        if ($record->metodo_entrega === 'delivery') {
                            $tokens = Usuario::where('estado_repartidor', 'aprobado')
                                ->whereNotNull('fcm_token')
                                ->pluck('fcm_token')
                                ->toArray();

                            FcmPushService::enviar(
                                $tokens,
                                'Nuevo pedido disponible 🛵',
                                'Nuevo pedido listo para entregar',
                                ['tipo' => 'nuevo_pedido', 'pedido_id' => $record->id]
                            );
                        }

                        Notification::make()
                            ->title('Pedido listo para entrega')
                            ->success()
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
            ->defaultSort('created_at', 'asc');
    }

    public static function getRelations(): array
    {
        return [];
    }

    public static function getPages(): array
    {
        return [
            'index' => Pages\ListProduccion::route('/'),
        ];
    }

    public static function getEloquentQuery(): Builder
    {
        return parent::getEloquentQuery()
            ->whereIn('estado', ['pendiente_validacion', 'preparando'])
            ->with(['cliente', 'detalles.producto']);
    }
}
