<?php

namespace App\Filament\Resources;

use App\Filament\Resources\LiquidacionResource\Pages;
use App\Models\Usuario;
use Filament\Forms;
use Filament\Forms\Form;
use Filament\Notifications\Notification;
use Filament\Resources\Resource;
use Filament\Tables;
use Filament\Tables\Table;
use Illuminate\Database\Eloquent\Builder;

class LiquidacionResource extends Resource
{
    protected static ?string $navigationGroup = 'Usuarios';
    protected static ?int $navigationSort = 2;

    protected static ?string $model = Usuario::class;

    protected static ?string $navigationIcon = 'heroicon-o-currency-dollar';

    protected static ?string $navigationLabel = 'Liquidación';

    public static function getEloquentQuery(): Builder
    {
        return parent::getEloquentQuery()
            ->where('estado_repartidor', 'aprobado');
    }

    public static function form(Form $form): Form
    {
        return $form
            ->schema([
                Forms\Components\TextInput::make('nombre_completo')
                    ->disabled(),
                Forms\Components\TextInput::make('balance')
                    ->numeric()
                    ->prefix('$')
                    ->disabled(),
            ]);
    }

    public static function table(Table $table): Table
{
    return $table
        ->columns([
            Tables\Columns\TextColumn::make('nombre_completo')
                ->label('Repartidor')
                ->searchable()
                ->sortable(),
            Tables\Columns\TextColumn::make('cedula'),
            Tables\Columns\TextColumn::make('facultad')
                ->placeholder('—'),
            Tables\Columns\TextColumn::make('balance')
                ->label('Balance acumulado')
                ->money('USD')
                ->sortable()
                ->badge()
                ->color(fn ($state): string => $state > 0 ? 'success' : 'gray'),
        ])
        ->filters([
            //
        ])
        ->actions([
            Tables\Actions\Action::make('pagar_balance')
                ->label('Resetear / Pagar')
                ->icon('heroicon-o-banknotes')
                ->color('warning')
                ->visible(fn (Usuario $record): bool => $record->balance > 0)
                ->requiresConfirmation()
                ->modalDescription('Esto reseteará el balance a $0.00, confirmando que ya se realizó el pago al repartidor fuera del sistema. ¿Confirmas?')
                ->form([
                    Forms\Components\Textarea::make('observaciones')
                        ->label('Observaciones (opcional)')
                        ->placeholder('Ej: Transferencia Banco Pichincha #1234'),
                ])
                ->action(function (Usuario $record, array $data) {
                    $montoLiquidado = $record->balance;

                    // En una transaccion: si falla el sellado de los pedidos,
                    // no puede quedar una liquidacion cobrada sin viajes, ni
                    // un balance en cero sin liquidacion.
                    $viajesPagados = \Illuminate\Support\Facades\DB::transaction(
                        function () use ($record, $montoLiquidado, $data) {
                            $liquidacion = \App\Models\Liquidacion::create([
                                'usuario_id'    => $record->id,
                                'monto_pagado'  => $montoLiquidado,
                                'observaciones' => $data['observaciones'] ?? null,
                            ]);

                            // Sella los viajes que este pago cubre: los
                            // entregados por este repartidor que aun no
                            // pertenecen a ninguna liquidacion. Es lo que
                            // permite al repartidor ver en su billetera que
                            // viajes ya le pagaron.
                            $sellados = \App\Models\Pedido::where('repartidor_id', $record->id)
                                ->where('estado', 'entregado')
                                ->whereNull('liquidacion_id')
                                ->update(['liquidacion_id' => $liquidacion->id]);

                            $record->update(['balance' => 0]);

                            return $sellados;
                        }
                    );

                    // El repartidor se entera AL INSTANTE, sin tener que
                    // arrastrar para refrescar: su app ya esta suscrita al
                    // canal privado usuario.{id}.
                    \App\Support\Eventos::emitir(
                        new \App\Events\BalanceActualizado($record->fresh(), 'liquidacion')
                    );

                    Notification::make()
                        ->title('Balance liquidado')
                        ->body("Se reseteó el balance de {$record->nombre_completo} (\${$montoLiquidado}), cubriendo {$viajesPagados} viaje(s).")
                        ->success()
                        ->send();
                }),
            Tables\Actions\ViewAction::make(),
        ])
        ->bulkActions([
            //
        ]);
}

    public static function getPages(): array
    {
        return [
            'index' => Pages\ListLiquidacions::route('/'),
        ];
    }
}
